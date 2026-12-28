import mysql from 'mysql2/promise'
import { createClient } from 'redis'
import { createServer } from 'node:http'
import { randomUUID } from 'node:crypto'
import { readFileSync } from 'node:fs'

// 전용 로컬 주소만 사용한다. 업무 설정·실제 공급자·인증 키를 읽지 않는다.
const pool = mysql.createPool({ host: '127.0.0.1', port: 33414, user: 'root', password: 'stage4-local-only', database: 'stage4', connectionLimit: 3, ssl: { ca: readFileSync(new URL('./evidence/mysql-ca.pem', import.meta.url)) } })
const redis = createClient({ url: 'redis://127.0.0.1:6414', socket: { reconnectStrategy: () => 100 }, disableOfflineQueue: true })
redis.on('error', () => {})
await redis.connect()
const release = "if redis.call('GET',KEYS[1]) == ARGV[1] then return redis.call('DEL',KEYS[1]) else return 0 end"
const provider = process.env.STAGE4_PROVIDER
if (!/^http:\/\/127\.0\.0\.1:\d+$/.test(provider)) throw new Error('LOCAL_MOCK_ONLY')
const send = (res, status, data) => { res.writeHead(status, { 'content-type': 'application/json' }); res.end(JSON.stringify(data)) }
const server = createServer(async (req, res) => {
  try {
    let raw = ''; for await (const chunk of req) { raw += chunk; if (raw.length > 2048) throw new Error('INVALID') }
    const { mode, id, language = 'en', leaseMs = 2000, redisMs = leaseMs } = JSON.parse(raw)
    if (!['mysql', 'hybrid'].includes(mode) || !/^case-[a-z0-9-]+$/.test(id) || !['en', 'ja', 'zh-CN'].includes(language)) return send(res, 400, { state: 'INVALID' })
    const [[source]] = await pool.execute('SELECT version,deleted FROM sources WHERE id=?', [id])
    if (!source || source.deleted) return send(res, 404, { state: 'MISSING' })
    const keys = [mode, id, source.version, language]
    const [[cached]] = await pool.execute('SELECT result FROM jobs WHERE mode=? AND resource_id=? AND source_version=? AND language=? AND status=\'DONE\'', keys)
    if (cached) return send(res, 200, { state: 'CACHED', result: cached.result })
    const token = randomUUID(), lockKey = `stage4:${keys.join(':')}`
    let locked = false
    if (mode === 'hybrid') {
      try { locked = (await redis.set(lockKey, token, { NX: true, PX: redisMs })) === 'OK' }
      catch { return send(res, 503, { state: 'REDIS_UNAVAILABLE' }) }
      if (!locked) return send(res, 202, { state: 'BUSY' })
    }
    try {
      await pool.execute('INSERT IGNORE INTO jobs(mode,resource_id,source_version,language) VALUES(?,?,?,?)', keys)
      const [claimed] = await pool.execute('UPDATE jobs SET owner=?,fence=fence+1,lease_until=TIMESTAMPADD(MICROSECOND,?,UTC_TIMESTAMP(6)),status=\'RUNNING\' WHERE mode=? AND resource_id=? AND source_version=? AND language=? AND status<>\'DONE\' AND (owner IS NULL OR lease_until<=UTC_TIMESTAMP(6))', [token, leaseMs * 1000, ...keys])
      if (!claimed.affectedRows) return send(res, 202, { state: 'BUSY' })
      const [[job]] = await pool.execute('SELECT fence FROM jobs WHERE mode=? AND resource_id=? AND source_version=? AND language=? AND owner=?', [...keys, token])
      if (!job) return send(res, 202, { state: 'LOST' })
      // 여기까지는 자동 커밋 문장이다. 외부 HTTP 호출 중 DB 연결·트랜잭션을 점유하지 않는다.
      const answer = await fetch(provider + '/translate', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ key: `${mode}:${id}:${language}`, fence: job.fence }), signal: AbortSignal.timeout(15000) })
      const result = await answer.json()
      const [saved] = await pool.execute('UPDATE jobs j JOIN sources s ON s.id=j.resource_id SET j.status=\'DONE\',j.result=? WHERE j.mode=? AND j.resource_id=? AND j.source_version=? AND j.language=? AND j.owner=? AND j.fence=? AND j.lease_until>UTC_TIMESTAMP(6) AND s.version=j.source_version AND s.deleted=FALSE', [result.text, ...keys, token, job.fence])
      if (!saved.affectedRows) {
        await pool.execute('UPDATE jobs SET status=\'OBSOLETE\' WHERE mode=? AND resource_id=? AND source_version=? AND language=? AND owner=? AND fence=?', [...keys, token, job.fence])
      }
      send(res, 200, { state: saved.affectedRows ? 'SAVED' : 'DISCARDED', fence: job.fence })
    } finally {
      if (locked) { try { await redis.eval(release, { keys: [lockKey], arguments: [token] }) } catch { /* 잠금은 TTL로 복구하며 오류 원문을 기록하지 않는다. */ } }
    }
  } catch { if (!res.writableEnded) send(res, 503, { state: 'FAILED' }) }
})
await new Promise(resolve => server.listen(0, '127.0.0.1', resolve))
process.send?.({ port: server.address().port })
process.on('message', async message => {
  if (message === 'stop') { server.closeAllConnections(); server.close(); await pool.end(); await redis.destroy(); process.exit(0) }
})
