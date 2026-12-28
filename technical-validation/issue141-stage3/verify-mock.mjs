import assert from 'node:assert/strict'
import { createServer } from 'node:http'
import { readFileSync, writeFileSync } from 'node:fs'

// 이전 계획은 이력으로 보존한다. 이 실행은 실제 공급자·업무 API·DB를 사용하지 않는다.
const cases = [], received = []
let omit = null
const server = createServer(async (req, res) => {
  let body = ''; for await (const chunk of req) body += chunk
  const data = JSON.parse(body); received.push(data)
  res.writeHead(200, { 'content-type': 'application/json' })
  res.end(JSON.stringify({ items: data.items.filter(item => item.id !== omit)
    .map(item => ({ id: item.id, text: '모의 번역 결과' })) }))
})
await new Promise(resolve => server.listen(0, '127.0.0.1', resolve))
const endpoint = `http://127.0.0.1:${server.address().port}`
const cache = new Map()
async function translate(items, language = 'en', batch = true) {
  const pending = items.filter(item => !cache.has(`${item.id}:${item.version}:${language}`))
  for (const group of batch ? (pending.length ? [pending] : []) : pending.map(item => [item])) {
    const response = await fetch(endpoint, { method: 'POST', headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ language, items: group }) })
    const data = await response.json()
    for (const result of data.items) {
      const original = group.find(item => item.id === result.id)
      if (original && typeof result.text === 'string') cache.set(`${original.id}:${original.version}:${language}`, result.text)
    }
  }
}
const check = async (name, action) => {
  const before = received.length
  try { await action(); cases.push({ name, passed: true, mockCalls: received.length - before }) }
  catch { cases.push({ name, passed: false, mockCalls: received.length - before }) }
}
const synthetic = (count, prefix) => Array.from({ length: count }, (_, index) => ({ id: `${prefix}-${index}`, version: 1, text: `합성 검증 문장 ${index}` }))
try {
  for (const [name, count] of [['게시글 제목·본문', 2], ['현재 댓글 페이지', 5], ['목록 제목 20건', 20]]) {
    await check(`${name}: 개별 ${count}회·배치 1회`, async () => {
      cache.clear(); const items = synthetic(count, name); let before = received.length
      await translate(items, 'en', false); assert.equal(received.length - before, count)
      cache.clear(); before = received.length
      await translate(items, 'en', true); assert.equal(received.length - before, 1)
    })
  }
  await check('동일 버전·언어 재조회 추가 호출 0회 및 다른 언어·버전 분리', async () => {
    cache.clear(); const items = synthetic(2, '재사용')
    await translate(items); let before = received.length
    await translate(items); assert.equal(received.length, before)
    await translate(items, 'ja'); assert.equal(received.length, before + 1)
    await translate(items.map(item => ({ ...item, version: 2 }))); assert.equal(received.length, before + 2)
  })
  await check('배치 누락은 성공 항목을 유지하고 누락 1건만 재처리', async () => {
    cache.clear(); const items = synthetic(5, '부분실패'); omit = items[2].id
    await translate(items); assert.equal(cache.size, 4)
    omit = null; await translate(items)
    assert.equal(received.at(-1).items.length, 1); assert.equal(received.at(-1).items[0].id, items[2].id)
    assert.equal(cache.size, 5)
  })
  await check('A·B 공용 제한 대역과 추천용 예약 한도 기본 동작', () => {
    // 공유 원자 카운터의 대역이다. 실제 Redis 분산 원자성·장애 검증은 수행하지 않는다.
    const shared = { total: 0, translation: 0 }
    const admit = kind => {
      if (shared.total >= 3 || (kind === 'translation' && shared.translation >= 2)) return false
      shared.total++; if (kind === 'translation') shared.translation++; return true
    }
    const serverA = () => admit('translation'), serverB = () => admit('translation')
    assert.equal(serverA(), true); assert.equal(serverB(), true); assert.equal(serverA(), false)
    assert.equal(admit('recommendation'), true); assert.equal(admit('recommendation'), false)
  })
} finally { server.closeAllConnections(); await new Promise(resolve => server.close(resolve)) }
writeFileSync(new URL('./evidence/mock-results.json', import.meta.url), JSON.stringify({ stage: 3,
  cases, passed: cases.filter(item => item.passed).length, failed: cases.filter(item => !item.passed).length,
  realGeminiCalls: 0, paidApiCalls: 0, loadTestPerformed: false,
  limitation: '합성 자료·루프백 HTTP·메모리 캐시/공유 카운터 대역. 실제 번역 품질·토큰·지연 및 Redis 원자성은 입증하지 않음.' }, null, 2))
console.log(JSON.stringify({ passed: cases.filter(item => item.passed).length, failed: cases.filter(item => !item.passed).length, realGeminiCalls: 0 }))
process.exitCode = cases.every(item => item.passed) ? 0 : 1
