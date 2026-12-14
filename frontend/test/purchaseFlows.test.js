import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/suppliers' })
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? dom.window : dom.window[name] })
}
Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { userAgent: dom.window.navigator.userAgent, locks: { request: (_name, callback) => callback() } } })
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom' })
test.after(async () => { await vite.close(); dom.window.close() })
const { SuppliersPage, OrdersPage } = await vite.ssrLoadModule('/src/pages/purchase/PurchasePages.jsx')
const { signIn } = await vite.ssrLoadModule('/src/auth/session.js')
const { loadChoices } = await vite.ssrLoadModule('/src/api/purchaseApi.js')
const owner = { accountId: 1, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
const point = document.getElementById('root')
const ok = data => Response.json({ code: 'SUCCESS', data })
const order = { id: 9, supplierId: 1, supplierName: '삭제 거래처', orderedOn: '2026-12-11', items: [{ itemId: 2, itemName: '삭제 품목', quantity: 3 }] }
test('활성 선택지가 100개를 넘으면 다음 페이지도 조회한다', async () => {
  const pages = []
  const result = await loadChoices(async ({ page, size }) => {
    pages.push({ page, size })
    return { items: Array.from({ length: page === 0 ? 100 : 1 }, (_, index) => ({ id: page * 100 + index + 1 })), totalElements: 101 }
  })
  assert.equal(result.length, 101)
  assert.deepEqual(pages, [{ page: 0, size: 100 }, { page: 1, size: 100 }])
})
async function mount(t, { orders = false, account = owner, handler }) {
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url.endsWith('/login')) return ok({ accessToken: `test.${Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')}.test`, expiresIn: 900 })
    if (url === '/api/auth/me') return ok(account)
    const parsed = new URL(url, location.origin)
    return handler(parsed.pathname, parsed.searchParams, options)
  })
  await signIn('owner', {})
  const root = createRoot(point)
  t.after(async () => { await act(async () => root.unmount()) })
  await act(async () => root.render(React.createElement(orders ? OrdersPage : SuppliersPage, { account, storeId: '21' })))
}
async function click(text) {
  const button = [...point.querySelectorAll('button')].find(row => row.textContent === text)
  assert.ok(button, text)
  await act(async () => button.click())
}
async function change(name, value) {
  const input = point.querySelector(`[name="${name}"]`)
  const prototype = input.tagName === 'SELECT' ? dom.window.HTMLSelectElement.prototype : dom.window.HTMLInputElement.prototype
  await act(async () => {
    Object.getOwnPropertyDescriptor(prototype, 'value').set.call(input, value)
    input.dispatchEvent(new dom.window.Event(input.tagName === 'SELECT' ? 'change' : 'input', { bubbles: true }))
  })
}
test('거래처 저장 권한 오류는 입력과 목록을 유지한다', async t => {
  await mount(t, { handler(path, query, options) {
    if (options.method === 'POST') return Response.json({ code: 'ENTITLEMENT_REQUIRED', message: '이용권을 확인해 주세요.' }, { status: 403 })
    return ok({ items: [{ id: 1, name: '기존 거래처', contact: null }], totalElements: 1 })
  } })
  await click('거래처 등록'); await change('name', '입력 유지'); await click('거래처 저장')
  assert.equal(point.querySelector('[name="name"]').value, '입력 유지')
  assert.match(point.textContent, /기존 거래처/)
  assert.match(point.textContent, /이용권을 확인/)
  assert.equal([...point.querySelectorAll('button')].find(row => row.textContent === '거래처 저장').disabled, true)
})

test('연락처 수정은 자동 하이픈과 일반 문자열·null 요청 계약을 유지한다', async t => {
  const saved = []
  await mount(t, { handler(path, query, options) {
    const supplier = { id: 1, name: '전화 검증', contact: '0212345678' }
    if (options.method === 'PUT') { const body = JSON.parse(options.body); saved.push(body); return ok({ ...supplier, ...body }) }
    if (path.endsWith('/1')) return ok(supplier)
    return ok({ items: [supplier], totalElements: 1 })
  } })
  await click('전화 검증'); await click('거래처 수정')
  assert.equal(point.querySelector('[name="contact"]').value, '02-1234-5678')
  await change('contact', '01012345678')
  assert.equal(point.querySelector('[name="contact"]').value, '010-1234-5678')
  await change('contact', 'sales@test.com'); await click('거래처 저장')
  assert.equal(saved.at(-1).contact, 'sales@test.com')
  await click('거래처 수정'); await change('contact', ''); await click('거래처 저장')
  assert.equal(saved.at(-1).contact, null)
})

test('수량 오류가 있는 다품목 폼은 입력을 유지하고 행을 위쪽에 정렬한다', async t => {
  await mount(t, { orders: true, handler(path) {
    if (path.endsWith('/suppliers')) return ok({ items: [{ id: 1, name: '유통' }], totalElements: 1 })
    if (path.endsWith('/items')) return ok({ items: [{ id: 2, name: '우유' }, { id: 3, name: '원두' }], totalElements: 2 })
    return ok({ items: [], totalElements: 0 })
  } })
  await click('발주 등록'); await change('supplierId', '1'); await change('orderedOn', '2026-12-14')
  await change('items[0].itemId', '2'); await click('품목 추가'); await change('items[1].itemId', '3')
  for (const value of ['0', '-1', '1.5']) {
    await change('items[0].quantity', value); await change('items[1].quantity', value); await click('발주 저장')
    for (const index of [0, 1]) {
      const input = point.querySelector(`[name="items[${index}].quantity"]`)
      assert.equal(input.value, value)
      assert.equal(input.getAttribute('aria-invalid'), 'true')
      const row = input.parentElement.parentElement.parentElement
      assert.match(row.className, /items-start/)
      assert.doesNotMatch(row.className, /items-end/)
    }
  }
})
test('발주 페이지 이동은 적용 필터를 유지하고 새 조건 적용은 첫 페이지로 이동한다', async t => {
  const requests = []
  await mount(t, { orders: true, handler(path, query) {
    if (path.endsWith('/orders')) { requests.push(new URLSearchParams(query)); return ok({ items: [order], totalElements: 41 }) }
    return ok({ items: [], totalElements: 0 })
  } })
  await change('fromDate', '2026-12-01'); await change('toDate', '2026-12-31'); await click('조회')
  await click('다음')
  assert.equal(requests.at(-1).get('page'), '1'); assert.equal(requests.at(-1).get('fromDate'), '2026-12-01')
  await change('fromDate', '2026-12-02'); await click('조회')
  assert.equal(requests.at(-1).get('page'), '0'); assert.equal(requests.at(-1).get('fromDate'), '2026-12-02')
})
test('삭제 참조는 상세와 수정에 남고 신규 발주 선택지에서는 제외된다', async t => {
  await mount(t, { orders: true, handler(path) {
    if (path.endsWith('/orders')) return ok({ items: [order], totalElements: 1 })
    if (path.endsWith('/orders/9')) return ok(order)
    return ok({ items: [], totalElements: 0 })
  } })
  await click('2026-12-11'); await click('발주 수정')
  assert.match(point.querySelector('form [name="supplierId"]').textContent, /삭제 거래처.*비활성/)
  assert.match(point.querySelector('form [name="items[0].itemId"]').textContent, /삭제 품목.*비활성/)
  await click('취소'); await click('발주 등록')
  assert.doesNotMatch(point.querySelector('form [name="supplierId"]').textContent, /삭제 거래처/)
})
test('만료 점주는 빈 목록 조회만 제공한다', async t => {
  await mount(t, { account: { ...owner, ownerContext: { entitlementState: 'EXPIRED' } }, handler() { return ok({ items: [], totalElements: 0 }) } })
  assert.match(point.textContent, /활성 거래처가 없습니다/)
  assert.equal([...point.querySelectorAll('button')].some(row => row.textContent === '거래처 등록'), false)
})

test('이전 필터의 늦은 응답은 현재 발주 이력을 덮어쓰지 않는다', async t => {
  const delayed = Promise.withResolvers()
  await mount(t, { orders: true, handler(path, query) {
    if (path.endsWith('/orders')) {
      if (!query.get('fromDate')) return delayed.promise
      return ok({ items: [{ ...order, supplierName: '현재 조건 거래처' }], totalElements: 1 })
    }
    return ok({ items: [], totalElements: 0 })
  } })
  await change('fromDate', '2026-12-01'); await click('조회')
  assert.match(point.querySelector('tbody').textContent, /현재 조건 거래처/)
  await act(async () => delayed.resolve(ok({ items: [{ ...order, supplierName: '이전 조건 거래처' }], totalElements: 1 })))
  assert.match(point.querySelector('tbody').textContent, /현재 조건 거래처/)
  assert.doesNotMatch(point.querySelector('tbody').textContent, /이전 조건 거래처/)
})

test('발주 상세 조회 실패를 같은 화면에서 재시도한다', async t => {
  let failed = true
  await mount(t, { orders: true, handler(path) {
    if (path.endsWith('/orders')) return ok({ items: [order], totalElements: 1 })
    if (path.endsWith('/orders/9')) return failed ? Response.json({ code: 'INTERNAL_ERROR', message: '상세 조회 실패' }, { status: 500 }) : ok(order)
    return ok({ items: [], totalElements: 0 })
  } })
  await click('2026-12-11')
  assert.match(point.textContent, /상세 조회 실패/)
  failed = false; await click('상세 다시 조회')
  assert.match(point.textContent, /발주 상세/)
  assert.match(point.textContent, /삭제 품목/)
})
