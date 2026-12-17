import assert from 'node:assert/strict'
import test from 'node:test'
import React from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'

globalThis.window = { addEventListener() {} }
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }

const vite = await createServer({
  server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom',
})
test.after(async () => { await vite.close() })
const { ReceiptHistory } = await vite.ssrLoadModule('/src/pages/receipts/ReceiptHistory.jsx')

const items = [{ id: 7, name: '원두', baseUnit: 'G' }]
const render = props => renderToStaticMarkup(React.createElement(ReceiptHistory, {
  items, page: 0, listing: {}, detail: {}, ...props,
}))

test('실입고 이력 화면은 로딩과 빈 결과를 구분하고 오류에 재조회 동작을 제공한다', () => {
  const loading = render({ listing: { loading: true } })
  assert.match(loading, /실입고 이력을 불러오는 중입니다/)
  assert.doesNotMatch(loading, /조건에 맞는 입고 기록이 없습니다/)

  const empty = render({ page: 1, listing: { result: { items: [], size: 20, totalElements: 0 } } })
  assert.match(empty, /조건에 맞는 입고 기록이 없습니다/)
  assert.match(empty, /실입고 이력 페이지/)
  assert.match(empty, /2 페이지/)

  const failed = render({ listing: { error: { message: '조회하지 못했습니다.' } } })
  assert.match(failed, /조회하지 못했습니다/)
  assert.match(failed, /이력 다시 조회/)
  assert.doesNotMatch(failed, /조건에 맞는 입고 기록이 없습니다/)
})

test('실입고 이력과 상세는 최초 수량과 0인 유효 수량을 구분하고 삭제 품목 행을 보존한다', () => {
  const receipt = {
    id: '9007199254740993',
    receivedAt: '2026-12-10T15:30:00Z',
    cancelled: true,
    items: [
      { lineId: 1, itemId: 7, quantity: '9007199254740995', effectiveQuantity: 0 },
      { lineId: 2, itemId: 8, quantity: 7, effectiveQuantity: 0 },
    ],
  }
  const html = render({
    listing: { result: { items: [receipt], size: 20, totalElements: '9007199254740993' } },
    detail: { result: receipt },
    selectedId: receipt.id,
  })

  assert.match(html, /실입고 상세/)
  assert.match(html, /취소됨/)
  assert.match(html, /최초 수량/)
  assert.match(html, /유효 수량/)
  assert.match(html, /9,007,199,254,740,995g/)
  assert.match(html, /품목 #8/)
  assert.match(html, /<dd[^>]*>7<\/dd>/)
  assert.match(html, /<button[^>]*aria-pressed="true"[^>]*aria-label="원두 상세 보기"/)
  assert.match(html, /12\. 11\./)
  assert.match(html, /<button(?![^>]*\sdisabled=)[^>]*>다음<\/button>/)
})
