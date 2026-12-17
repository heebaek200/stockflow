import assert from 'node:assert/strict'
import test from 'node:test'

const values = new Map()
globalThis.localStorage = {
  getItem: key => values.get(key) ?? null,
  setItem: (key, value) => values.set(key, String(value)),
  removeItem: key => values.delete(key),
}
globalThis.window = { addEventListener() {} }
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
Object.defineProperty(globalThis, 'navigator', {
  configurable: true,
  value: { locks: { request: (_name, callback) => callback() } },
})

const { signIn } = await import('../src/auth/session.js')
const { cancelReceipt, correctReceiptLine, createReceipt, getReceipt, listReceipts } = await import('../src/api/receiptApi.js')

test('실입고 API는 선택 필터, 요청 배열 순서와 64비트 정수 정밀도를 유지한다', async context => {
  const storeId = '9007199254740993'
  const receiptId = '9223372036854775807'
  const path = `/api/stores/${storeId}/receipts`
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  const calls = []
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/owners/login') {
      return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
    }
    if (url === '/api/auth/me') return Response.json({ data: { accountId: 1, role: 'OWNER' } })
    calls.push({ url, ...options })
    if (options.method === 'POST') {
      return new Response('{"data":{"id":9223372036854775807,"stocks":[{"itemId":9007199254740993,"quantity":9223372036854775807}]}}', {
        status: 201,
        headers: { 'Content-Type': 'application/json' },
      })
    }
    if (url === `${path}/${receiptId}`) {
      return new Response('{"data":{"id":9223372036854775807,"items":[{"lineId":2,"itemId":3,"quantity":9007199254740993,"effectiveQuantity":0}],"cancelled":true}}', {
        headers: { 'Content-Type': 'application/json' },
      })
    }
    return Response.json({ data: { items: [], page: 0, size: 20, totalElements: 0 } })
  })

  await signIn('owner', {})
  await listReceipts(storeId)
  await listReceipts(storeId, { page: 2, fromDate: '2026-12-01', toDate: '2026-12-11', itemId: receiptId })
  const detail = await getReceipt(storeId, receiptId)
  const requestKey = '53325d69-f262-4f70-ae07-92822738d8f6'
  const result = await createReceipt(storeId, {
    receivedAt: '2026-12-11T09:05:00+09:00',
    items: [
      { itemId: storeId, quantity: receiptId },
      { itemId: '3', quantity: '2' },
    ],
  }, requestKey)
  await correctReceiptLine(storeId, receiptId, '2', { quantity: '4', reason: '수량 정정' })
  await cancelReceipt(storeId, receiptId, { reason: '입력 실수' })

  assert.deepEqual(calls.map(({ url }) => url), [
    `${path}?page=0&size=20`,
    `${path}?page=2&size=20&fromDate=2026-12-01&toDate=2026-12-11&itemId=${receiptId}`,
    `${path}/${receiptId}`,
    path,
    `${path}/${receiptId}/lines/2/corrections`,
    `${path}/${receiptId}/cancellations`,
  ])
  assert.ok(calls.every(({ headers }) => headers.Authorization === `Bearer test.${token}.test`))
  assert.equal(calls[3].headers['Idempotency-Key'], requestKey)
  assert.equal(calls[3].body, '{"receivedAt":"2026-12-11T09:05:00+09:00","items":[{"itemId":9007199254740993,"quantity":9223372036854775807},{"itemId":3,"quantity":2}]}')
  assert.equal(calls[4].body, '{"quantity":4,"reason":"수량 정정"}')
  assert.equal(calls[5].body, '{"reason":"입력 실수"}')
  assert.deepEqual(detail.items, [{ lineId: 2, itemId: 3, quantity: storeId, effectiveQuantity: 0 }])
  assert.equal(detail.cancelled, true)
  assert.deepEqual(result, { id: receiptId, stocks: [{ itemId: storeId, quantity: receiptId }] })
})
