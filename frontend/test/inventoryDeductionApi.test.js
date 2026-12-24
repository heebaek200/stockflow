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

const { signIn } = await import('../src/auth/session.js')
const { createSale, createIssue } = await import('../src/api/inventoryApi.js')

test('판매·출고 재확인 시 최초 키와 본문을 전달하고 키 없는 호출은 헤더를 생략한다', async context => {
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  const calls = []
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/owners/login') {
      return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
    }
    if (url === '/api/auth/me') return Response.json({ data: { accountId: 1, role: 'OWNER' } })
    calls.push({ url, ...options })
    return Response.json({ data: { id: 1 } }, { status: 201 })
  })
  await signIn('owner', {})
  for (const [send, path, fields] of [
    [createSale, 'sales', { amount: null }],
    [createIssue, 'issues', { loss: false }],
    [createIssue, 'issues', { loss: true }],
  ]) {
    const key = crypto.randomUUID()
    const body = { itemId: '9007199254740993', quantity: '10', ...fields }
    await send('7', body, key)
    await send('7', body, key)
    await send('7', body)
    const [first, retry, legacy] = calls.splice(0)
    assert.equal(first.url, `/api/stores/7/${path}`)
    assert.equal(first.headers['Idempotency-Key'], key)
    assert.equal(retry.headers['Idempotency-Key'], key)
    assert.equal(Object.hasOwn(legacy.headers, 'Idempotency-Key'), false)
    assert.equal(first.body, JSON.stringify({ itemId: JSON.rawJSON(body.itemId), quantity: 10, ...fields }))
    assert.equal(retry.body, first.body)
    assert.equal(legacy.body, first.body)
  }
})
