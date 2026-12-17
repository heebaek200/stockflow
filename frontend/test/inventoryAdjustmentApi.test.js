import assert from 'node:assert/strict'
import test from 'node:test'

const storage = new Map()
globalThis.localStorage = {
  getItem: key => storage.get(key) ?? null,
  setItem: (key, value) => storage.set(key, String(value)),
  removeItem: key => storage.delete(key),
}
globalThis.window = { addEventListener() {} }
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
Object.defineProperty(globalThis, 'navigator', {
  configurable: true,
  value: { locks: { request: (_name, callback) => callback() } },
})

const {signIn} = await import('../src/auth/session.js')
const {cancelSale, correctSale} = await import('../src/api/inventoryApi.js')

test('판매 정정·취소 API는 계약한 경로와 정밀한 JSON 본문을 사용한다', async context => {
  const storeId = '9007199254740993'
  const saleId = '9223372036854775807'
  const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
  const calls = []
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/owners/login') {
      return Response.json({data: {accessToken: `test.${token}.test`, expiresIn: 900}})
    }
    if (url === '/api/auth/me') return Response.json({data: {accountId: 1, role: 'OWNER'}})
    calls.push({url, ...options})
    return new Response('{"data":{"movementIds":[1],"stocks":[]}}', {
      status: 201,
      headers: { 'Content-Type': 'application/json' },
    })
  })

  await signIn('owner', {})
  await correctSale(storeId, saleId, {quantity: '9007199254740993', amount: '1250', reason: '수량 정정'})
  await cancelSale(storeId, saleId, {reason: '판매 취소 사유'})

  assert.deepEqual(calls.map(call => call.url), [
    `/api/stores/${storeId}/sales/${saleId}/corrections`,
    `/api/stores/${storeId}/sales/${saleId}/cancellations`,
  ])
  assert.equal(calls[0].body, '{"quantity":9007199254740993,"amount":1250,"reason":"수량 정정"}')
  assert.equal(calls[1].body, '{"reason":"판매 취소 사유"}')
  assert.ok(calls.every(call => call.headers.Authorization === `Bearer test.${token}.test`))
})
