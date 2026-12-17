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
const {getStockAlertSettings, updateStockAlertSettings} = await import('../src/api/storeApi.js')

test('재고 알림 설정은 점포별로 조회하고 채널과 한국 시각을 그대로 저장한다', async context => {
  const storeId = '9007199254740993'
  const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
  const initial = {headerEnabled: true, emailEnabled: false, dailySendAt: '18:30'}
  const changed = {headerEnabled: false, emailEnabled: true, dailySendAt: '09:00'}
  const calls = []
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/owners/login') {
      return Response.json({data: {accessToken: `test.${token}.test`, expiresIn: 900}})
    }
    if (url === '/api/auth/me') return Response.json({data: {accountId: 1, role: 'OWNER'}})
    calls.push({url, ...options})
    if (options.method === 'GET') return Response.json({data: initial})
    if (JSON.parse(options.body).dailySendAt === '24:00') {
      return Response.json({
        status: 400, code: 'VALIDATION_FAILED', message: '입력값을 확인해 주세요.', data: null,
        errors: [{field: 'dailySendAt', code: 'INVALID_VALUE', message: '시각 오류'}], traceId: 'test',
      }, {status: 400})
    }
    return Response.json({data: changed})
  })

  await signIn('owner', {})
  assert.deepEqual(await getStockAlertSettings(storeId), initial)
  assert.deepEqual(await updateStockAlertSettings(storeId, changed), changed)
  await assert.rejects(updateStockAlertSettings(storeId, {...changed, dailySendAt: '24:00'}), {
    status: 400, code: 'VALIDATION_FAILED', fields: {dailySendAt: '시각 오류'},
  })
  assert.deepEqual(calls.map(call => call.method), ['GET', 'PUT', 'PUT'])
  assert.ok(calls.every(call => call.url === `/api/stores/${storeId}/settings/stock-alerts`))
  assert.ok(calls.every(call => call.headers.Authorization === `Bearer test.${token}.test`))
  assert.deepEqual(JSON.parse(calls[1].body), changed)
})
