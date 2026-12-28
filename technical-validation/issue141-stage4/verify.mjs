import assert from 'node:assert/strict'
import mysql from 'mysql2/promise'
import { createServer } from 'node:http'
import { fork, execFileSync } from 'node:child_process'
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
const root = fileURLToPath(new URL('.', import.meta.url)); process.chdir(root); mkdirSync('evidence', { recursive: true })
const db = await mysql.createConnection({ host: '127.0.0.1', port: 33414, user: 'root', password: 'stage4-local-only', database: 'stage4', multipleStatements: true, ssl: { ca: readFileSync('evidence/mysql-ca.pem') } })
await db.query(readFileSync('schema.sql', 'utf8'))
const events = [], held = new Map(), controls = new Map(), children = [], cases = []
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))
async function wait(condition) { const end = Date.now() + 6000; while (!await condition()) { if (Date.now() > end) throw new Error('WAIT_TIMEOUT'); await sleep(25) } }
const provider = createServer(async (req, res) => {
  let raw = ''; for await (const chunk of req) raw += chunk
  const body = JSON.parse(raw); events.push(body)
  if (held.has(body.key)) await new Promise(resolve => controls.set(body.key, [...(controls.get(body.key) ?? []), resolve]))
  res.writeHead(200, { 'content-type': 'application/json' }); res.end(JSON.stringify({ text: `합성 번역 ${body.fence}` }))
})
await new Promise(resolve => provider.listen(0, '127.0.0.1', resolve))
async function start() {
  const child = fork(new URL('./server.mjs', import.meta.url), [], { silent: true,
    env: { PATH: process.env.PATH, SystemRoot: process.env.SystemRoot, STAGE4_PROVIDER: `http://127.0.0.1:${provider.address().port}` } })
  children.push(child)
  child.stdout.on('data', () => {}); child.stderr.on('data', () => {})
  const info = await new Promise((resolve, reject) => { child.once('message', resolve); child.once('exit', () => reject(new Error('SERVER_EXIT'))) })
  return { child, url: `http://127.0.0.1:${info.port}` }
}
let A = await start(), B = await start()
const key = (mode, id, language = 'en') => `${mode}:${id}:${language}`
const count = k => events.filter(event => event.key === k).length
function unblock(k) { held.delete(k); for (const resolve of controls.get(k) ?? []) resolve(); controls.delete(k) }
async function seed(id) { await db.execute('INSERT INTO sources(id) VALUES(?)', [id]) }
async function call(server, mode, id, options = {}) {
  try { const r = await fetch(server.url, { method: 'POST', body: JSON.stringify({ mode, id, ...options }), signal: AbortSignal.timeout(16000) }); return { status: r.status, ...await r.json() } }
  catch { return { state: 'CONNECTION_CLOSED' } }
}
async function check(mode, name, action) {
  const before = events.length
  try { await action(); cases.push({ mode, name, passed: true, mockCalls: events.length - before }) }
  catch (error) { cases.push({ mode, name, passed: false, mockCalls: events.length - before,
    failureKind: error.code ?? error.name }) }
}
try {
  for (const mode of ['mysql', 'hybrid']) {
    await check(mode, 'A·B 동시 4요청의 공급자 1회 및 완료 재사용', async () => {
      const id = `case-${mode}-simultaneous`; await seed(id); const k = key(mode, id); held.set(k, true)
      const work = [call(A, mode, id), call(B, mode, id), call(A, mode, id), call(B, mode, id)]
      await wait(() => count(k) === 1); unblock(k)
      const results = await Promise.all(work); assert.equal(results.filter(x => x.state === 'SAVED').length, 1)
      assert.equal(count(k), 1); assert.equal((await call(B, mode, id)).state, 'CACHED'); assert.equal(count(k), 1)
    })
    await check(mode, 'en·ja 결과 분리 및 각각 재사용', async () => {
      const id = `case-${mode}-languages`; await seed(id)
      await Promise.all([call(A, mode, id), call(B, mode, id, { language: 'ja' })])
      assert.equal((await call(B, mode, id)).state, 'CACHED'); assert.equal((await call(A, mode, id, { language: 'ja' })).state, 'CACHED')
      assert.equal(count(key(mode, id)), 1); assert.equal(count(key(mode, id, 'ja')), 1)
      const [[row]] = await db.execute('SELECT COUNT(*) n FROM jobs WHERE mode=? AND resource_id=? AND status=\'DONE\'', [mode, id]); assert.equal(row.n, 2)
    })
    for (const change of ['edit', 'delete']) await check(mode, `번역 중 원문 ${change === 'edit' ? '수정' : '삭제'} 시 이전 결과 폐기`, async () => {
      const id = `case-${mode}-${change}`; await seed(id); const k = key(mode, id); held.set(k, true)
      const pending = call(A, mode, id); await wait(() => count(k) === 1)
      await db.execute(change === 'edit' ? 'UPDATE sources SET version=version+1 WHERE id=?' : 'UPDATE sources SET deleted=TRUE WHERE id=?', [id])
      unblock(k); assert.equal((await pending).state, 'DISCARDED')
      const [[row]] = await db.execute('SELECT COUNT(*) n FROM jobs WHERE mode=? AND resource_id=? AND status=\'DONE\'', [mode, id]); assert.equal(row.n, 0)
      if (change === 'edit') { assert.equal((await call(B, mode, id)).state, 'SAVED'); assert.equal((await call(A, mode, id)).state, 'CACHED') }
      else assert.equal((await call(B, mode, id)).status, 404)
    })
    await check(mode, '임대 만료 후 새 소유자의 저장과 이전 소유자 지연 저장 차단', async () => {
      const id = `case-${mode}-lease`; await seed(id); const k = key(mode, id); held.set(k, true)
      const first = call(A, mode, id, { leaseMs: 300 }); await wait(() => count(k) === 1); await sleep(450)
      const second = call(B, mode, id); await wait(() => count(k) === 2); unblock(k)
      const results = await Promise.all([first, second]); assert.equal(results[0].state, 'DISCARDED'); assert.equal(results[1].state, 'SAVED')
      const [[row]] = await db.execute('SELECT fence,status FROM jobs WHERE mode=? AND resource_id=?', [mode, id]); assert.equal(Number(row.fence), 2); assert.equal(row.status, 'DONE')
    })
    await check(mode, '외부 호출 대기 중 동일 작업·원문 잠금 즉시 획득 및 열린 트랜잭션 없음', async () => {
      const id = `case-${mode}-transaction`; await seed(id); const k = key(mode, id); held.set(k, true)
      const work = call(A, mode, id); await wait(() => count(k) === 1)
      await db.query('SET SESSION innodb_lock_wait_timeout=1'); const started = Date.now()
      await db.beginTransaction()
      await db.execute('SELECT * FROM sources WHERE id=? FOR UPDATE', [id]); await db.execute('SELECT * FROM jobs WHERE mode=? AND resource_id=? FOR UPDATE', [mode, id])
      await db.commit(); assert.ok(Date.now() - started < 1000)
      const [transactions] = await db.query('SELECT trx_mysql_thread_id FROM information_schema.innodb_trx'); assert.equal(transactions.length, 0)
      unblock(k); assert.equal((await work).state, 'SAVED')
    })
    await check(mode, '호출 이후 서버 강제 종료와 임대 만료 복구: 공급자 2회 가능', async () => {
      const id = `case-${mode}-crash`; await seed(id); const k = key(mode, id); held.set(k, true)
      const first = call(A, mode, id, { leaseMs: 350 }); await wait(() => count(k) === 1)
      A.child.kill('SIGKILL'); await first; await sleep(500)
      const recovery = call(B, mode, id); await wait(() => count(k) === 2); unblock(k)
      assert.equal((await recovery).state, 'SAVED'); assert.equal(count(k), 2); A = await start()
    })
  }
  await check('hybrid', 'Redis 잠금만 먼저 만료되어도 MySQL 임대가 중복 호출 차단', async () => {
    const id = 'case-hybrid-redis-short'; await seed(id); const k = key('hybrid', id); held.set(k, true)
    const work = call(A, 'hybrid', id, { leaseMs: 2500, redisMs: 200 }); await wait(() => count(k) === 1); await sleep(300)
    assert.equal((await call(B, 'hybrid', id)).state, 'BUSY'); assert.equal(count(k), 1); unblock(k); assert.equal((await work).state, 'SAVED')
  })
  await check('both', 'Redis 장애 중 진행 작업 보존·신규 hybrid 차단·MySQL 방식 지속 및 복구', async () => {
    const id = 'case-hybrid-redis-down'; await seed(id); const k = key('hybrid', id); held.set(k, true)
    const work = call(A, 'hybrid', id); await wait(() => count(k) === 1)
    execFileSync('docker', ['stop', 'stockflow-141-stage4-redis'], { stdio: 'ignore' }); await sleep(250)
    const fresh = 'case-hybrid-down-new'; await seed(fresh)
    assert.equal((await call(B, 'hybrid', fresh)).state, 'REDIS_UNAVAILABLE'); assert.equal(count(key('hybrid', fresh)), 0)
    unblock(k); assert.equal((await work).state, 'SAVED'); assert.equal((await call(B, 'hybrid', id)).state, 'CACHED')
    const mysqlId = 'case-mysql-redis-down'; await seed(mysqlId); assert.equal((await call(B, 'mysql', mysqlId)).state, 'SAVED')
    execFileSync('docker', ['start', 'stockflow-141-stage4-redis'], { stdio: 'ignore' }); await sleep(750)
    assert.equal((await call(B, 'hybrid', fresh)).state, 'SAVED')
  })
} finally {
  for (const k of held.keys()) unblock(k)
  for (const child of children) if (child.exitCode === null && !child.killed) child.send('stop')
  await sleep(150); for (const child of children) if (child.exitCode === null && !child.killed) child.kill('SIGKILL')
  provider.closeAllConnections(); await new Promise(resolve => provider.close(resolve)); await db.end()
}
writeFileSync('evidence/results.json', JSON.stringify({ stage: 4, cases, passed: cases.filter(x => x.passed).length,
  failed: cases.filter(x => !x.passed).length, mockProviderCalls: events.length, realGeminiCalls: 0,
  node: process.version, serverProcessesStarted: children.length, loadTest: false }, null, 2))
console.log(JSON.stringify({ passed: cases.filter(x => x.passed).length, failed: cases.filter(x => !x.passed).length }))
process.exitCode = cases.every(x => x.passed) ? 0 : 1
