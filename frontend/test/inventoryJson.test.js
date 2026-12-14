import assert from 'node:assert/strict'
import test from 'node:test'
import { request } from '../src/api/http.js'
import { inventoryJsonInteger, parseInventoryJson } from '../src/api/inventoryJson.js'

test('품목 쓰기 요청에서 수량 0, null, 64비트 최대값을 계약의 JSON 타입으로 보낸다', async context => {
  const fetch = context.mock.method(globalThis, 'fetch', async () => Response.json({ data: {} }))
  await request('/api/stores/21/items/7', {
    method: 'PUT',
    body: {
      defaultSaleUnitPrice: inventoryJsonInteger('9223372036854775807'),
      shortageThreshold: inventoryJsonInteger('0'),
      overstockThreshold: inventoryJsonInteger(null),
    },
    parseJson: parseInventoryJson,
  })
  assert.equal(fetch.mock.calls[0].arguments[1].body,
    '{"defaultSaleUnitPrice":9223372036854775807,"shortageThreshold":0,"overstockThreshold":null}')
})

test('품목 응답에서 큰 ID·재고 버전·음수 변동량을 반올림 없이 읽는다', async context => {
  context.mock.method(globalThis, 'fetch', async () => new Response(
    '{"data":{"stock":{"itemId":9007199254740993,"version":9223372036854775807,"quantity":0},"items":[{"quantityDelta":-9007199254740993}]}}',
    { headers: { 'Content-Type': 'application/json' } },
  ))
  assert.deepEqual(await request('/api/stores/21/items/7/stock/movements', { parseJson: parseInventoryJson }), {
    stock: { itemId: '9007199254740993', version: '9223372036854775807', quantity: 0 },
    items: [{ quantityDelta: '-9007199254740993' }],
  })
})

test('품목 삭제의 204 응답은 숫자 응답 판독기를 호출하지 않는다', async context => {
  context.mock.method(globalThis, 'fetch', async () => new Response(null, { status: 204 }))
  const parseJson = context.mock.fn(parseInventoryJson)
  assert.equal(await request('/api/stores/21/items/7', { method: 'DELETE', parseJson }), undefined)
  assert.equal(parseJson.mock.callCount(), 0)
})
