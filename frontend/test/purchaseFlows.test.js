import { dialogHarness } from './support/dialogs.js'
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
const dialogs = await dialogHarness(vite, window)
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
test('서버 상한을 넘는 전체 선택지는 부분 성공 대신 오류를 반환한다', async () => {
  const pages = []
  await assert.rejects(loadChoices(async ({ page }) => {
    pages.push(page)
    return { items: [{ id: 1 }], totalElements: '2147483701', size: 100 }
  }), /전체 목록을 불러올 수 없습니다/)
  assert.deepEqual(pages, [0])
})
async function mount(t, { orders = false, account = owner, handler, stock }) {
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url.endsWith('/login')) return ok({ accessToken: `test.${Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')}.test`, expiresIn: 900 })
    if (url === '/api/auth/me') return ok(account)
    const parsed = new URL(url, location.origin)
    if (parsed.pathname.endsWith('/stock')) return stock ? stock(parsed.pathname) : ok({ quantity: 10, unit: 'G', version: 1 })
    return handler(parsed.pathname, parsed.searchParams, options)
  })
  await signIn('owner', {})
  const root = createRoot(point)
  t.after(async () => { await act(async () => root.unmount()) })
  await act(async () => root.render(dialogs.wrap(React.createElement(orders ? OrdersPage : SuppliersPage, { account, storeId: '21' }))))
}
const scope = () => point.querySelector('dialog[open]') ?? point
async function openOrder() {
  await act(async () => point.querySelector('.order-record .entry-open').click())
}
async function click(text) {
  const button = [...scope().querySelectorAll('button')].find(row => row.textContent === text
    || row.querySelector('strong')?.textContent === text || row.getAttribute('aria-label') === text)
  assert.ok(button, text)
  await act(async () => button.click())
}
async function change(name, value) {
  const input = scope().querySelector(`[name="${name}"]`)
  const prototype = input.tagName === 'SELECT' ? dom.window.HTMLSelectElement.prototype : dom.window.HTMLInputElement.prototype
  await act(async () => {
    Object.getOwnPropertyDescriptor(prototype, 'value').set.call(input, value)
    input.dispatchEvent(new dom.window.Event(input.tagName === 'SELECT' ? 'change' : 'input', { bubbles: true }))
  })
}
test('거래처 저장 권한 오류는 입력과 목록을 유지한다', async t => {
  await mount(t, { handler(path, query, options) {
    if (options.method === 'POST') return Response.json({ code: 'ENTITLEMENT_REQUIRED', message: '이용권을 확인해 주세요.', traceId: 'qa-purchase-trace' }, { status: 403 })
    return ok({ items: [{ id: 1, name: '기존 거래처', contact: null }], totalElements: 1 })
  } })
  await click('거래처 등록'); await change('name', '입력 유지'); await click('거래처 저장')
  assert.equal(scope().querySelector('[name="name"]').value, '입력 유지')
  assert.match(point.textContent, /기존 거래처/)
  assert.match(point.textContent, /이용권 상태를 확인할 수 없어/)
  assert.equal(point.querySelector('a[href="/billing"]')?.textContent, '결제·환불로 이동')
  assert.match(point.textContent, /qa-purchase-trace/)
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
  assert.equal(scope().querySelector('[name="contact"]').value, '02-1234-5678')
  await change('contact', '01012345678')
  assert.equal(scope().querySelector('[name="contact"]').value, '010-1234-5678')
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
  await change('supplierId', '1'); await change('orderedOn', '2026-12-14')
  await change('items[0].itemId', '2'); await click('품목 추가'); await change('items[1].itemId', '3')
  for (const [index, row] of point.querySelectorAll('.receipt-line').entries()) {
    assert.deepEqual([...row.querySelectorAll('label')].map(label => label.textContent), ['품목', '수량'])
    assert.equal(row.querySelector('legend').textContent, `발주 품목 ${index + 1}`)
    assert.equal(row.querySelector('button').textContent, `품목 ${index + 1} 제거`)
    assert.match(row.querySelector('.line-stock').textContent, /현재고 10 g/)
  }
  for (const value of ['0', '-1', '1.5']) {
    await change('items[0].quantity', value); await change('items[1].quantity', value); await click('발주 저장')
    for (const index of [0, 1]) {
      const input = scope().querySelector(`[name="items[${index}].quantity"]`)
      assert.equal(input.value, value)
      assert.equal(input.getAttribute('aria-invalid'), 'true')
      const row = input.closest('.receipt-line')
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
test('조회 전용 점주가 검색한 품목만 표시해도 발주 건수와 페이지를 유지하고 전체 조회 시 해제한다', async t => {
  const requests = []
  const current = { ...order, items: [
    { itemId: 2, itemName: '원두', quantity: 500, baseUnit: 'G' },
    { itemId: 3, itemName: '쿠키', quantity: 7, baseUnit: 'EA' },
  ] }
  await mount(t, { orders: true, account: { ...owner, ownerContext: { entitlementState: 'INACTIVE' } },
    handler(path, query) {
      if (path.endsWith('/items')) return ok({ items: [{ id: 2, name: '원두' }, { id: 3, name: '쿠키' }], totalElements: 2 })
      requests.push(query.get('itemId'))
      return ok({ items: [current], totalElements: 41 })
    } })
  const toggle = point.querySelector('.entry-history input[type="checkbox"]')
  const lines = () => [...point.querySelectorAll('.order-record li')].map(line => line.textContent)
  assert.equal(toggle.disabled, true)
  await change('itemId', '3')
  assert.equal(toggle.disabled, true)
  await click('조회')
  assert.equal(toggle.checked, false)
  assert.deepEqual(lines(), ['원두500g', '쿠키7개'])
  await act(async () => toggle.click())
  await change('itemId', '2')
  assert.deepEqual(lines(), ['쿠키7개'])
  await click('다음')
  assert.deepEqual(lines(), ['쿠키7개'])
  await act(async () => toggle.click())
  assert.deepEqual(lines(), ['원두500g', '쿠키7개'])
  assert.match(point.textContent, /2 페이지 · 총 41건/)
  assert.deepEqual(requests, [null, '3', '3'])
  await act(async () => toggle.click())
  await change('itemId', ''); await click('조회')
  assert.equal(toggle.disabled, true)
  assert.equal(toggle.checked, false)
  assert.deepEqual(lines(), ['원두500g', '쿠키7개'])
})
test('삭제 참조는 상세와 수정에 남고 신규 발주 선택지에서는 제외된다', async t => {
  await mount(t, { orders: true, handler(path) {
    if (path.endsWith('/orders')) return ok({ items: [order], totalElements: 1 })
    if (path.endsWith('/orders/9')) return ok(order)
    return ok({ items: [], totalElements: 0 })
  } })
  await openOrder(); await click('발주 수정')
  assert.match(scope().querySelector('form [name="supplierId"]').textContent, /삭제 거래처.*비활성/)
  assert.match(scope().querySelector('form [name="items[0].itemId"]').textContent, /삭제 품목.*비활성/)
  await click('취소'); await click('닫기')
  assert.doesNotMatch(scope().querySelector('form [name="supplierId"]').textContent, /삭제 거래처/)
})
test('만료 점주는 빈 목록 조회만 제공한다', async t => {
  await mount(t, { account: { ...owner, ownerContext: { entitlementState: 'INACTIVE' } }, handler() { return ok({ items: [], totalElements: 0 }) } })
  assert.match(point.textContent, /활성 거래처가 없습니다/)
  assert.match(point.textContent, /이용권이 만료되어/)
  assert.equal(point.querySelector('a[href="/billing"]')?.textContent, '결제·환불로 이동')
  assert.equal([...point.querySelectorAll('button')].some(row => row.textContent === '거래처 등록'), false)
})

test('만료 점주도 거래처 조회 없이 발주 검색 품목의 오류를 확인하고 품목만 재조회할 수 있다', async t => {
  const queries = []
  let suppliers = 0, items = 0
  await mount(t, { orders: true, account: { ...owner, ownerContext: { entitlementState: 'INACTIVE' } },
    handler(path, query) {
      if (path.endsWith('/orders')) {
        queries.push(query.get('itemId'))
        return ok({ items: [order], totalElements: 1 })
      }
      if (path.endsWith('/suppliers')) suppliers++
      if (path.endsWith('/items') && ++items > 1) return ok({ items: [{ id: 7, name: '우유' }], totalElements: 1 })
      return Response.json({ code: 'INTERNAL_ERROR', message: '검색 품목 조회 실패' }, { status: 500 })
    },
  })
  assert.match(point.textContent, /검색 품목 조회 실패/)
  assert.match(point.querySelector('.entry-table').textContent, /삭제 품목/)
  await click('품목 다시 조회')
  assert.doesNotMatch(point.textContent, /검색 품목 조회 실패/)
  assert.equal(point.querySelector('.order-form'), null)
  assert.equal(suppliers, 0)
  assert.equal(items, 2)
  await change('itemId', '7')
  await click('조회')
  assert.deepEqual(queries, [null, '7'])
})

test('거래처 조회 실패 중에도 전체 활성 품목을 검색하고 거래처만 재시도한다', async t => {
  let suppliers = 0, items = 0
  const filters = []
  await mount(t, { orders: true, handler(path, query) {
    if (path.endsWith('/orders')) {
      filters.push(query.get('itemId'))
      return ok({ items: [], totalElements: 0 })
    }
    if (path.endsWith('/items')) {
      items++
      return ok({ items: [{ id: 7, name: '우유', baseUnit: 'ML' }], totalElements: 1 })
    }
    return ++suppliers === 1 ? Response.json({ code: 'INTERNAL_ERROR', message: '거래처 조회 실패' }, { status: 500 })
      : ok({ items: [{ id: 1, name: '유업' }], totalElements: 1 })
  } })
  assert.match(point.textContent, /거래처 조회 실패/)
  await change('itemId', '7')
  await click('조회')
  assert.deepEqual(filters, [null, '7'])
  await click('거래처 다시 조회')
  assert.equal(point.querySelector('.entry-filters select').value, '7')
  assert.ok(point.querySelector('.order-form'))
  assert.equal(items, 1)
  assert.equal(suppliers, 2)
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
  await openOrder()
  assert.match(point.textContent, /상세 조회 실패/)
  failed = false; await click('상세 다시 조회')
  assert.match(point.textContent, /발주 상세/)
  assert.match(point.textContent, /삭제 품목/)
})

test('거래처 페이지 실패 후 이전 목록을 숨기고 같은 페이지를 재시도한다', async t => {
  let fail = true
  const calls = []
  await mount(t, { handler(path, query) {
    calls.push(query.get('page'))
    if (query.get('page') === '1' && fail) return Response.json({ message: '목록 실패' }, { status: 500 })
    return ok({ items: [{ id: query.get('page') === '1' ? 2 : 1, name: query.get('page') === '1' ? '다음 거래처' : '이전 거래처' }], totalElements: 21 })
  } })
  await click('다음')
  assert.equal(point.querySelector('.supplier-list'), null)
  assert.doesNotMatch(point.textContent, /이전 거래처/)
  fail = false; await click('다시 조회')
  assert.match(point.querySelector('.supplier-list').textContent, /다음 거래처/)
  assert.deepEqual(calls, ['0', '1', '1'])
})

test('발주 기간 실패 후 이전 목록을 숨기고 같은 필터를 재시도한다', async t => {
  let fail = true
  const calls = []
  await mount(t, { orders: true, handler(path, query) {
    if (path.endsWith('/orders')) {
      calls.push(query.get('fromDate'))
      if (query.get('fromDate') && fail) return Response.json({ message: '기간 조회 실패' }, { status: 500 })
      return ok({ items: [{ ...order, supplierName: query.get('fromDate') ? '새 기간 거래처' : '이전 기간 거래처' }], totalElements: 1 })
    }
    return ok({ items: [], totalElements: 0 })
  } })
  await change('fromDate', '2026-12-01'); await click('조회')
  assert.equal(point.querySelector('tbody'), null)
  assert.doesNotMatch(point.textContent, /이전 기간 거래처/)
  fail = false; await click('다시 조회')
  assert.match(point.querySelector('tbody').textContent, /새 기간 거래처/)
  assert.deepEqual(calls, [null, '2026-12-01', '2026-12-01'])
})

for (const orders of [false, true]) for (const first of ['PUT', 'DELETE']) {
  test(`${orders ? '발주' : '거래처'} ${first} 지연 중 중복·반대 변경을 차단하고 실패 초안을 보존한다`, async t => {
    const pending = Promise.withResolvers(), calls = []
    const current = { ...order, items: [{ ...order.items[0], baseUnit: 'G' }] }
    await mount(t, { orders, handler(path, query, options) {
      if (['PUT', 'DELETE'].includes(options.method)) { calls.push(options.method); return pending.promise }
      if (path.endsWith('/orders/9')) return ok(current)
      if (path.endsWith('/orders')) return ok({ items: [current], totalElements: 1 })
      if (path.endsWith('/items')) return ok({ items: [{ id: 2, name: '원두', baseUnit: 'G' }], totalElements: 1 })
      if (path.endsWith('/suppliers/1')) return ok({ id: 1, name: '유통', contact: null })
      return ok({ items: [{ id: 1, name: '유통', contact: null }], totalElements: 1 })
    } })
    if (orders) await openOrder()
    else await click('유통')
    await click(orders ? '발주 수정' : '거래처 수정')
    await change(orders ? 'items[0].quantity' : 'name', orders ? '7' : '작성 초안')
    const form = scope().querySelector(orders ? '[name="orderedOn"]' : '[name="name"]').closest('form')
    const submit = () => form.dispatchEvent(new dom.window.Event('submit', { bubbles: true, cancelable: true }))
    const remove = [...scope().querySelectorAll('button')].find(row => row.textContent === (orders ? '발주 삭제' : '거래처 삭제'))
    await act(async () => { if (first === 'PUT') { submit(); submit() } else { remove.click(); remove.click() } })
    if (first === 'DELETE') await dialogs.accept()
    else if (orders) await dialogs.accept('저장')
    await act(async () => { submit(); remove.click() })
    assert.deepEqual(calls, [first])
    assert.equal(form.querySelector('button[type="submit"]').disabled, true)
    assert.equal(remove.disabled, true)
    await act(async () => pending.resolve(Response.json({ message: '변경 실패', code: 'INTERNAL_ERROR' }, { status: 500 })))
    assert.equal(scope().querySelector(orders ? '[name="items[0].quantity"]' : '[name="name"]').value, orders ? '7' : '작성 초안')
    assert.match(point.textContent, /변경 실패/)
  })
}

test('동명 거래처는 연락처로 구분하고 두 번째 거래처 ID를 저장한다', async t => {
  const saved = []
  await mount(t, { orders: true, handler(path, query, options) {
    if (options.method === 'POST') { const value = JSON.parse(options.body); saved.push(value); return ok({ ...order, supplierId: value.supplierId }) }
    if (path.endsWith('/suppliers')) return ok({ items: [{ id: 1, name: '바다유통', contact: '02-1111-1111' }, { id: 2, name: '바다유통', contact: '0222222222' }, { id: 3, name: '연락처없음', contact: null }], totalElements: 3 })
    if (path.endsWith('/items')) return ok({ items: [{ id: 2, name: '원두', baseUnit: 'G' }], totalElements: 1 })
    return path.endsWith('/9') ? ok(order) : ok({ items: [], totalElements: 0 })
  } })
  const select = scope().querySelector('[name="supplierId"]')
  assert.match(select.textContent, /바다유통 · 02-1111-1111/)
  assert.match(select.textContent, /바다유통 · 02-2222-2222/)
  assert.match(select.textContent, /연락처없음 · 연락처 없음/)
  await change('supplierId', '2'); await change('orderedOn', '2026-12-14'); await change('items[0].itemId', '2'); await change('items[0].quantity', '500'); await click('발주 저장')
  assert.match(scope().textContent, /바다유통 · 02-2222-2222/)
  await dialogs.accept('저장')
  assert.equal(saved[0].supplierId, 2)
  assert.equal(select.value, '')
})

test('발주 화면은 현재 단위 대신 저장 단위를 쓰고 null 단위 수량을 잠근다', async t => {
  const current = { ...order, items: [{ itemId: 2, itemName: '원두', quantity: 500, baseUnit: 'G' }, { itemId: 3, itemName: '기존 품목', quantity: 7, baseUnit: null }] }
  await mount(t, { orders: true, handler(path) {
    if (path.endsWith('/orders')) return ok({ items: [current], totalElements: 1 })
    if (path.endsWith('/orders/9')) return ok(current)
    if (path.endsWith('/items')) return ok({ items: [{ id: 2, name: '원두', baseUnit: 'ML' }, { id: 4, name: '새 품목', baseUnit: 'EA' }], totalElements: 2 })
    return ok({ items: [], totalElements: 0 })
  } })
  assert.match(point.querySelector('tbody').textContent, /500g/)
  await change('itemId', '2'); await click('조회')
  await act(async () => point.querySelector('.entry-history input[type="checkbox"]').click())
  assert.doesNotMatch(point.querySelector('tbody').textContent, /기존 품목/)
  await openOrder(); assert.match(scope().querySelector('ul').textContent, /500g/)
  assert.match(scope().querySelector('ul').textContent, /기존 품목/)
  await click('발주 수정')
  assert.equal(scope().querySelector('[name="items[0].quantity"]').labels[0].textContent, '수량 (g)')
  assert.equal(scope().querySelector('[name="items[1].itemId"]').value, '3')
  assert.match(scope().querySelector('[name="items[0].itemId"]').selectedOptions[0].textContent, /원두 · g/)
  assert.equal(scope().querySelector('[name="items[1].quantity"]').disabled, true)
  assert.match(scope().querySelector('[name="items[1].itemId"]').textContent, /단위 확인 불가/)
  await click('품목 추가'); await change('items[2].itemId', '4')
  assert.match(scope().querySelector('[name="items[2].itemId"]').selectedOptions[0].textContent, /새 품목 · 개/)
})

test('마지막 페이지 삭제 후 유효한 이전 페이지로 보정한다', async t => {
  let deleted = false
  await mount(t, { handler(path, query, options) {
    if (options.method === 'DELETE') { deleted = true; return new Response(null, { status: 204 }) }
    if (path.endsWith('/21')) return ok({ id: 21, name: '마지막 거래처' })
    const page = Number(query.get('page') ?? 0)
    return ok({ items: page === 1 && deleted ? [] : [{ id: page === 1 ? 21 : 1, name: page === 1 ? '마지막 거래처' : '첫 거래처' }], totalElements: deleted ? 20 : 21 })
  } })
  await click('다음'); await click('마지막 거래처'); await click('거래처 삭제')
  await dialogs.accept()
  assert.match(point.textContent, /1 페이지/)
  assert.match(point.querySelector('.supplier-list').textContent, /첫 거래처/)
})

for (const scenario of ['제거 후 재추가', '다른 품목 변경 후 재선택']) {
  test(`단위 미확인 품목 ${scenario} 시 저장 수량을 복원하고 저장한다`, async t => {
    const previous = { ...order, items: [{ itemId: 2, itemName: '기존 품목', quantity: 7, baseUnit: null }, { itemId: 3, itemName: '유지 품목', quantity: 2, baseUnit: 'G' }] }
    const sent = []
    await mount(t, { orders: true, handler(path, query, options) {
      if (options.method === 'PUT') { sent.push(JSON.parse(options.body)); return ok(previous) }
      if (path.endsWith('/orders/9')) return ok(previous)
      if (path.endsWith('/orders')) return ok({ items: [previous], totalElements: 1 })
      if (path.endsWith('/suppliers')) return ok({ items: [{ id: 1, name: '유통' }], totalElements: 1 })
      return ok({ items: [{ id: 2, name: '기존 품목', baseUnit: 'ML' }, { id: 3, name: '유지 품목', baseUnit: 'G' }, { id: 4, name: '다른 품목', baseUnit: 'EA' }], totalElements: 3 })
    } })
    await openOrder(); await click('발주 수정')
    let index = 0
    if (scenario === '제거 후 재추가') { await click('품목 1 제거'); await click('품목 추가'); index = 1 }
    else { await change('items[0].itemId', '4'); await change('items[0].quantity', '99') }
    await change(`items[${index}].itemId`, '2')
    const quantity = scope().querySelector(`[name="items[${index}].quantity"]`)
    assert.equal(quantity.value, '7')
    assert.equal(quantity.disabled, true)
    await click('발주 저장')
    await dialogs.accept('저장')
    assert.equal(sent.length, 1)
    assert.equal(sent[0].items.find(row => row.itemId === 2).quantity, 7)
    assert.equal(scope().querySelector('[name="orderedOn"]'), null)
  })
}

for (const orders of [false, true]) test(`점원은 ${orders ? '발주' : '거래처'} 목록·선택지를 요청하지 않는다`, async t => {
  const calls = []
  await mount(t, { orders, account: { accountId: 2, role: 'STAFF' }, handler(path) {
    calls.push(path)
    return ok({ items: [], totalElements: 0 })
  } })
  assert.match(point.textContent, /권한 없음/)
  assert.equal(point.querySelector('form'), null)
  assert.deepEqual(calls, [])
})

test('새 발주는 확인 취소·저장 실패 후에도 초안과 현재고를 보존하고 재시도 성공 시에만 비운다', async t => {
  const calls = []
  await mount(t, { orders: true, handler(path, query, options) {
    if (path.endsWith('/suppliers')) return ok({ items: [{ id: 1, name: '유통' }], totalElements: 1 })
    if (path.endsWith('/items')) return ok({ items: [{ id: 2, name: '원두', baseUnit: 'G' }], totalElements: 1 })
    if (options.method === 'POST') {
      calls.push({ path, body: JSON.parse(options.body) })
      if (calls.length === 1) return Response.json({ code: 'INTERNAL_ERROR', message: '발주 저장 실패' }, { status: 500 })
      return ok(order)
    }
    return ok({ items: [], totalElements: 0 })
  } })
  await change('supplierId', '1')
  await change('orderedOn', '2026-12-14')
  await change('items[0].itemId', '2')
  await change('items[0].quantity', '700')
  await click('발주 저장')
  assert.match(scope().textContent, /유통.*원두.*700g/)
  await click('취소')
  assert.equal(calls.length, 0)
  await click('발주 저장')
  await dialogs.accept('저장')
  assert.match(point.textContent, /발주 저장 실패/)
  assert.match(point.querySelector('.line-stock').textContent, /현재고 10 g/)
  assert.equal(point.querySelector('[name="items[0].quantity"]').value, '700')
  await click('발주 저장')
  await dialogs.accept('저장')
  const expected = { path: '/api/stores/21/orders', body: { supplierId: 1, orderedOn: '2026-12-14', items: [{ itemId: 2, quantity: 700 }] } }
  assert.deepEqual(calls, [expected, expected])
  assert.equal(point.querySelector('[name="items[0].quantity"]').value, '')
  assert.equal(point.querySelector('.line-stock'), null)
})

test('참고용 현재고만 다시 조회할 때 작성하던 수량과 선택 품목을 유지한다', async t => {
  const calls = []
  await mount(t, { orders: true, handler(path) {
    if (path.endsWith('/suppliers')) return ok({ items: [{ id: 1, name: '유통' }], totalElements: 1 })
    if (path.endsWith('/items')) return ok({ items: [{ id: 2, name: '우유', baseUnit: 'ML' }], totalElements: 1 })
    return ok({ items: [], totalElements: 0 })
  }, stock(path) {
    calls.push(path)
    if (calls.length === 1) return Response.json({ code: 'INTERNAL_ERROR', message: '재고 조회 실패' }, { status: 500 })
    return ok({ itemId: 2, quantity: 1300, unit: 'ML', version: 2 })
  } })
  await change('items[0].itemId', '2')
  await change('items[0].quantity', '2000')
  assert.match(point.textContent, /재고 조회 실패/)
  await click('현재고 다시 조회')
  assert.deepEqual(calls, Array(2).fill('/api/stores/21/items/2/stock'))
  assert.match(point.querySelector('.line-stock').textContent, /현재고 1,300 mL/)
  assert.equal(point.querySelector('[name="items[0].quantity"]').value, '2000')
  assert.equal(point.querySelector('[name="items[0].itemId"]').value, '2')
})

test('이용권 만료 시에도 기존 발주의 조회·검색은 제공하고 등록과 편집은 숨긴다', async t => {
  await mount(t, { orders: true, account: { ...owner, ownerContext: { entitlementState: 'EXPIRED' } }, handler(path) {
    if (path.endsWith('/orders')) return ok({ items: [order], totalElements: 1 })
    if (path.endsWith('/orders/9')) return ok(order)
    return ok({ items: [], totalElements: 0 })
  } })
  assert.equal(point.querySelector('.order-form'), null)
  assert.ok(point.querySelector('.entry-filters'))
  await openOrder()
  assert.match(scope().textContent, /삭제 거래처/)
  assert.doesNotMatch(scope().textContent, /발주 수정|발주 삭제/)
})
