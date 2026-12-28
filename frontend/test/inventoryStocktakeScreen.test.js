import { dialogHarness } from './support/dialogs.js'
import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores/21/stocktakes' })
const { window } = dom
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? window : window[name] })
}
Object.defineProperty(globalThis, 'navigator', {
  configurable: true,
  value: { userAgent: window.navigator.userAgent, locks: { request: (_name, callback) => callback() } },
})
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true

const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom' })
test.after(async () => { await vite.close(); window.close() })
const [{ StocktakesPage }, { signIn }] = await Promise.all([
  vite.ssrLoadModule('/src/pages/inventory/StocktakesPage.jsx'),
  vite.ssrLoadModule('/src/auth/session.js'),
])
const dialogs = await dialogHarness(vite, window)
const mountPoint = document.getElementById('root')
const ok = data => Response.json({ status: 200, code: 'SUCCESS', message: 'ok', data, errors: [], traceId: 'test' })

test('실사 저장 중 이용권 만료를 받으면 결제 안내를 표시하고 추가 저장을 막는다', async context => {
  const account = { accountId: 1, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
  let writes = 0
  await mount(context, account, async (url, options = {}) => {
    const method = options.method ?? 'GET'
    const path = new URL(url, window.location.origin).pathname
    if (method === 'GET' && path === '/api/stores/21/items') return ok({
      items: [{ id: 7, name: '원두', itemKind: 'INGREDIENT', baseUnit: 'G' }], totalElements: 1,
    })
    if (method === 'GET' && path === '/api/stores/21/items/7/stock') return ok({ itemId: 7, quantity: 10, unit: 'G', version: 2 })
    if (method === 'GET' && path === '/api/stores/21/stocktakes') return ok({ page: 0, size: 20, totalElements: 0, items: [] })
    if (method === 'POST' && path === '/api/stores/21/stocktakes') {
      writes++
      return Response.json({ code: 'ENTITLEMENT_REQUIRED', message: '이용권을 확인해 주세요.', traceId: 'qa-stocktake-denied' }, { status: 403 })
    }
    return undefined
  })

  await fill(mountPoint.querySelector('input[name="countedQuantity"]'), '9')
  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent === '실사 저장'))
  assert.match(mountPoint.textContent, /이용권 상태를 확인할 수 없어/)
  assert.equal(mountPoint.querySelector('a[href="/billing"]')?.textContent, '결제·환불로 이동')
  assert.match(mountPoint.textContent, /qa-stocktake-denied/)
  assert.equal(mountPoint.querySelectorAll('[role="alert"]').length, 0)
  assert.equal(mountPoint.querySelector('input[name="countedQuantity"]').disabled, true)
  await act(async () => mountPoint.querySelector('form').requestSubmit())
  assert.equal(writes, 1)
})

async function click(button) {
  assert.ok(button)
  const save = button.textContent === '실사 저장'
  await act(async () => button.click())
  if (save) await dialogs.accept('저장')
}

async function fill(input, value) {
  assert.ok(input)
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(input, value)
    input.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
}

async function mount(context, account, fetchHandler, onApiError) {
  sessionStorage.clear()
  localStorage.clear()
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  const unexpected = []
  context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    if (url === `/api/auth/${account.role === 'STAFF' ? 'staff' : 'owners'}/login`) {
      return ok({ accessToken: `test.${token}.test`, expiresIn: 900 })
    }
    if (url === '/api/auth/me') return ok(account)
    const response = await fetchHandler(url, options)
    if (response) return response
    unexpected.push(`${options.method ?? 'GET'} ${url}`)
    return Response.json({ status: 500, code: 'INTERNAL_ERROR', message: 'unexpected', errors: [], traceId: 'test' }, { status: 500 })
  })
  await signIn(account.role === 'STAFF' ? 'staff' : 'owner', {})
  const root = createRoot(mountPoint)
  context.after(async () => {
    await act(async () => root.unmount())
    assert.deepEqual(unexpected, [])
  })
  await act(async () => root.render(dialogs.wrap(React.createElement(StocktakesPage, { account, storeId: '21', onApiError }))))
  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))
}

test('실사 충돌에서는 기존 입력을 보존하고 변동을 확인한 뒤에만 최신 버전으로 다시 저장한다', async context => {
  const submitted = []
  const movementsQueries = []
  let historyQueries = 0
  let saveCount = 0
  const account = { accountId: 1, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
  await mount(context, account, async (url, options = {}) => {
    const method = options.method ?? 'GET'
    const parsed = new URL(url, window.location.origin)
    if (method === 'GET' && parsed.pathname === '/api/stores/21/items') {
      return ok({ items: [{ id: 7, name: '원두', itemKind: 'INGREDIENT', baseUnit: 'G' }], totalElements: 1 })
    }
    if (method === 'GET' && parsed.pathname === '/api/stores/21/items/7/stock') {
      return ok({ itemId: 7, quantity: 10, unit: 'G', version: 2 })
    }
    if (method === 'GET' && parsed.pathname === '/api/stores/21/items/7/stock/movements') {
      movementsQueries.push(parsed.searchParams.get('afterVersion'))
      const secondConflict = saveCount > 1
      return ok({ stock: { itemId: 7, quantity: secondConflict ? 9 : 8, unit: 'G', version: secondConflict ? 4 : 3 }, items: [
        { id: 70, version: 3, type: 'SALE', occurredAt: '2026-12-15T01:00:00Z', quantityDelta: -2 },
        ...(secondConflict ? [{ id: 71, version: 4, type: 'RECEIPT', occurredAt: '2026-12-15T01:01:00Z', quantityDelta: 1 }] : []),
      ] })
    }
    if (method === 'POST' && parsed.pathname === '/api/stores/21/stocktakes') {
      submitted.push(JSON.parse(options.body))
      saveCount += 1
      if (saveCount < 3) return Response.json({ status: 409, code: 'STOCKTAKE_STALE', message: '실사 중 재고가 변경되었습니다.', errors: [], traceId: `stocktake-conflict-${saveCount}` }, { status: 409 })
      return Response.json({ status: 201, code: 'SUCCESS', message: 'ok', data: {
        id: 81, stock: { itemId: 7, quantity: 7, unit: 'G', version: 5 },
      }, errors: [], traceId: 'test' }, { status: 201 })
    }
    if (method === 'GET' && parsed.pathname === '/api/stores/21/stocktakes') {
      historyQueries += 1
      return ok({ page: 0, size: 20, totalElements: 0, items: [] })
    }
    return undefined
  })

  assert.match(mountPoint.textContent, /현재고 10 g/)
  const input = mountPoint.querySelector('input[name="countedQuantity"]')
  await fill(input, '7')
  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent === '실사 저장'))

  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))
  assert.equal(submitted.length, 1)
  assert.deepEqual(submitted[0], { itemId: 7, countedQuantity: 7, expectedVersion: 2 })
  assert.equal(input.value, '7')
  assert.match(mountPoint.textContent, /최신 현재고: 8 g/)
  assert.match(mountPoint.textContent, /판매/)
  assert.match(mountPoint.textContent, /-2 g/)
  assert.deepEqual(movementsQueries, ['2'])
  assert.match(mountPoint.querySelector('.entry-balance').textContent, /조정 수량-1 g/)
  const panel = mountPoint.querySelector('[aria-labelledby="stocktake-conflict-title"]')
  const details = panel.querySelector('details')
  assert.equal(details.open, false)
  await click(details.querySelector('summary'))
  assert.equal(details.querySelector('code').textContent, 'stocktake-conflict-1')
  await fill(input, '6')
  assert.equal(panel.querySelector('details[open] code')?.textContent, 'stocktake-conflict-1')
  await fill(input, '7')
  // 충돌 확인 전 폼 직접 제출도 저장 요청을 추가하지 않는다.
  await act(async () => input.form.requestSubmit())
  assert.equal(mountPoint.querySelector('dialog[open]'), null)
  assert.equal(submitted.length, 1)

  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent.includes('최신 재고 확인 후 다시 저장')))
  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))
  assert.equal(submitted.length, 2)
  assert.deepEqual(submitted[1], { itemId: 7, countedQuantity: 7, expectedVersion: 3 })
  assert.deepEqual(movementsQueries, ['2', '2'])
  assert.match(mountPoint.textContent, /최신 현재고: 9 g/)
  assert.equal(input.value, '7')
  assert.equal(panel.querySelector('details').open, false)
  assert.equal(panel.querySelector('details code').textContent, 'stocktake-conflict-2')

  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent.includes('최신 재고 확인 후 다시 저장')))
  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))
  assert.equal(submitted.length, 3)
  assert.deepEqual(submitted[2], { itemId: 7, countedQuantity: 7, expectedVersion: 4 })
  assert.match(mountPoint.textContent, /실사를 저장했습니다/)
  assert.match(mountPoint.textContent, /현재고 7 g/)
  assert.match(mountPoint.textContent, /-2 조정/)
  assert.equal(mountPoint.contains(panel), false)
  assert.equal(historyQueries, 2)
})

test('충돌 후 빈 입력은 저장하지 않고 명시적 0은 최신 버전으로 저장한다', async context => {
  const submitted = []
  let historyQueries = 0
  const account = { accountId: 1, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
  await mount(context, account, async (url, options = {}) => {
    const method = options.method ?? 'GET'
    const parsed = new URL(url, window.location.origin)
    if (method === 'GET' && parsed.pathname === '/api/stores/21/items') {
      return ok({ items: [{ id: 7, name: '원두', itemKind: 'INGREDIENT', baseUnit: 'G' }], totalElements: 1 })
    }
    if (method === 'GET' && parsed.pathname === '/api/stores/21/items/7/stock') {
      return ok({ itemId: 7, quantity: 10, unit: 'G', version: 1 })
    }
    if (method === 'GET' && parsed.pathname === '/api/stores/21/items/7/stock/movements') {
      assert.equal(parsed.searchParams.get('afterVersion'), '1')
      return ok({ stock: { itemId: 7, quantity: 8, unit: 'G', version: 2 }, items: [
        { id: 70, version: 2, type: 'SALE', occurredAt: '2026-12-15T01:00:00Z', quantityDelta: -2 },
      ] })
    }
    if (method === 'POST' && parsed.pathname === '/api/stores/21/stocktakes') {
      submitted.push(JSON.parse(options.body))
      if (submitted.length === 1) {
        return Response.json({ status: 409, code: 'STOCKTAKE_STALE', message: '실사 중 재고가 변경되었습니다.', errors: [], traceId: 'test' }, { status: 409 })
      }
      return Response.json({ status: 201, code: 'SUCCESS', message: 'ok', data: {
        id: 82, stock: { itemId: 7, quantity: 0, unit: 'G', version: 3 },
      }, errors: [], traceId: 'test' }, { status: 201 })
    }
    if (method === 'GET' && parsed.pathname === '/api/stores/21/stocktakes') {
      historyQueries += 1
      return ok({ page: 0, size: 20, totalElements: 0, items: [] })
    }
    return undefined
  })

  const input = mountPoint.querySelector('input[name="countedQuantity"]')
  await fill(input, '7')
  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent === '실사 저장'))
  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))
  assert.equal(submitted.length, 1)
  assert.equal(input.value, '7')

  await fill(input, '')
  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent.includes('최신 재고 확인 후 다시 저장')))
  assert.equal(submitted.length, 1)
  assert.equal(input.value, '')
  assert.match(mountPoint.textContent, /실물 수량을 입력해 주세요/)

  await fill(input, '0')
  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent.includes('최신 재고 확인 후 다시 저장')))
  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))
  assert.equal(submitted.length, 2)
  assert.deepEqual(submitted[1], { itemId: 7, countedQuantity: 0, expectedVersion: 2 })
  assert.match(mountPoint.textContent, /실사를 저장했습니다/)
  assert.match(mountPoint.textContent, /현재고 0 g/)
  assert.equal(historyQueries, 2)
})

test('삭제된 품목 실사 저장은 점포 접근 오류로 전환하지 않고 입력을 보존한다', async context => {
  const reported = []
  let itemListQueries = 0
  const account = { accountId: 2, role: 'STAFF', entitlementActive: true, staffContext: { storeId: 21 } }
  await mount(context, account, async (url, options = {}) => {
    const method = options.method ?? 'GET'
    const parsed = new URL(url, window.location.origin)
    if (method === 'GET' && parsed.pathname === '/api/stores/21/items') {
      itemListQueries += 1
      const items = itemListQueries === 1
        ? [{ id: 7, name: '포도', itemKind: 'INGREDIENT', baseUnit: 'G' }, { id: 8, name: '사과', itemKind: 'INGREDIENT', baseUnit: 'EA' }]
        : [{ id: 8, name: '사과', itemKind: 'INGREDIENT', baseUnit: 'EA' }, { id: 9, name: '배', itemKind: 'INGREDIENT', baseUnit: 'EA' }]
      return ok({ items, totalElements: items.length })
    }
    if (method === 'GET' && parsed.pathname === '/api/stores/21/items/7/stock') {
      return ok({ itemId: 7, quantity: 10, unit: 'G', version: 1 })
    }
    if (method === 'POST' && parsed.pathname === '/api/stores/21/stocktakes') {
      return Response.json({ status: 404, code: 'RESOURCE_NOT_FOUND', message: '품목을 찾을 수 없습니다.', errors: [], traceId: 'test' }, { status: 404 })
    }
    if (method === 'GET' && parsed.pathname === '/api/stores/21/items/9/stock') {
      return ok({ itemId: 9, quantity: 3, unit: 'EA', version: 1 })
    }
    return undefined
  }, error => reported.push(error))

  const input = mountPoint.querySelector('input[name="countedQuantity"]')
  await fill(input, '12')
  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent === '실사 저장'))
  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))

  assert.equal(mountPoint.querySelector('input[name="countedQuantity"]').value, '12')
  assert.match(mountPoint.textContent, /선택한 품목이 삭제되어 실사를 저장할 수 없습니다/)
  assert.ok([...mountPoint.querySelectorAll('option')].some(option => option.textContent.includes('포도') && option.disabled))
  assert.ok([...mountPoint.querySelectorAll('option')].some(option => option.textContent.includes('배')))
  assert.deepEqual(reported, [])

  const select = mountPoint.querySelector('select[name="itemId"]')
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLSelectElement.prototype, 'value').set.call(select, '9')
    select.dispatchEvent(new window.Event('change', { bubbles: true }))
  })
  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))
  assert.equal(mountPoint.querySelector('input[name="countedQuantity"]').value, '')
  assert.match(mountPoint.textContent, /현재고 3 개/)
})

test('실사 이력 페이지 조회 중에도 입력 화면을 유지하고 이전·다음 페이지를 이동한다', async context => {
  const secondPage = Promise.withResolvers()
  const requestedPages = []
  const account = { accountId: 1, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
  await mount(context, account, async (url, options = {}) => {
    const method = options.method ?? 'GET'
    const parsed = new URL(url, window.location.origin)
    if (method === 'GET' && parsed.pathname === '/api/stores/21/items') {
      return ok({ items: [{ id: 7, name: '원두', itemKind: 'INGREDIENT', baseUnit: 'G' }], totalElements: 1 })
    }
    if (method === 'GET' && parsed.pathname === '/api/stores/21/items/7/stock') {
      return ok({ itemId: 7, quantity: 10, unit: 'G', version: 1 })
    }
    if (method === 'GET' && parsed.pathname === '/api/stores/21/stocktakes') {
      const page = Number(parsed.searchParams.get('page'))
      requestedPages.push(page)
      if (page === 1) return secondPage.promise
      return ok({ page: 0, size: 20, totalElements: 21, items: Array.from({ length: 20 }, (_, index) => ({
        id: 100 + index, itemId: 7, countedAt: '2026-12-15T01:00:00Z', countedQuantity: 10, expectedVersion: 1,
      })) })
    }
    return undefined
  })

  const input = mountPoint.querySelector('input[name="countedQuantity"]')
  await fill(input, '13')
  assert.ok([...mountPoint.querySelectorAll('button')].some(button => button.textContent === '다음'))
  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent === '다음'))
  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))
  assert.match(mountPoint.textContent, /실사 이력을 불러오는 중입니다/)
  assert.equal(mountPoint.querySelector('input[name="countedQuantity"]').value, '13')

  await act(async () => secondPage.resolve(ok({ page: 1, size: 20, totalElements: 21, items: [
    { id: 120, itemId: 7, countedAt: '2026-12-15T02:00:00Z', countedQuantity: 9, expectedVersion: 2 },
  ] })))
  assert.match(mountPoint.textContent, /2 페이지 · 총 21건/)
  assert.equal(mountPoint.querySelector('input[name="countedQuantity"]').value, '13')
  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent === '이전'))
  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))
  assert.match(mountPoint.textContent, /1 페이지 · 총 21건/)
  assert.deepEqual(requestedPages, [0, 1, 0])
  assert.equal(mountPoint.querySelector('input[name="countedQuantity"]').value, '13')
})

test('점원은 실사 입력을 사용할 수 있지만 점주 전용 실사 이력 요청과 화면은 없다', async context => {
  let historyRequested = false
  const account = { accountId: 2, role: 'STAFF', entitlementActive: true, staffContext: { storeId: 21 } }
  await mount(context, account, async (url, options = {}) => {
    const parsed = new URL(url, window.location.origin)
    if ((options.method ?? 'GET') === 'GET' && parsed.pathname === '/api/stores/21/items') {
      return ok({ items: [{ id: 7, name: '원두', itemKind: 'INGREDIENT', baseUnit: 'G' }], totalElements: 1 })
    }
    if ((options.method ?? 'GET') === 'GET' && parsed.pathname === '/api/stores/21/items/7/stock') {
      return ok({ itemId: 7, quantity: 10, unit: 'G', version: 2 })
    }
    if (parsed.pathname === '/api/stores/21/stocktakes') historyRequested = true
    return undefined
  })

  assert.ok(mountPoint.querySelector('input[name="countedQuantity"]'))
  assert.doesNotMatch(mountPoint.textContent, /실사 이력/)
  assert.equal(historyRequested, false)
})

for (const exists of [true, false]) {
  test(exists ? '품목 상세에서 지정한 64비트 ID로 실사를 시작한다'
    : '지정한 품목이 삭제되면 다른 품목의 재고를 읽거나 자동 선택하지 않는다', async context => {
    const id = '9007199254740993'
    window.history.replaceState(null, '', '/stores/21/stocktakes?itemId=' + id)
    context.after(() => window.history.replaceState(null, '', '/stores/21/stocktakes'))
    const account = { accountId: 2, role: 'STAFF', staffContext: { storeId: 21 }, entitlementActive: true }
    const items = [{ id: 7, name: '우유', baseUnit: 'ML' }]
    if (exists) items.push({ id, name: '원두', baseUnit: 'G' })
    await mount(context, account, async url => {
      const { pathname } = new URL(url, window.location.origin)
      if (pathname === '/api/stores/21/items') return ok({ items, totalElements: items.length })
      if (exists && pathname === '/api/stores/21/items/' + id + '/stock') {
        return ok({ itemId: id, quantity: 12, unit: 'G', version: 2 })
      }
    })
    assert.equal(mountPoint.querySelector('select[name="itemId"]').value, exists ? id : '')
    assert.equal(mountPoint.querySelector('input[name="countedQuantity"]').disabled, !exists)
    if (exists) assert.match(mountPoint.textContent, /현재고 12 g/)
    else {
      assert.match(mountPoint.textContent, /선택한 품목을 찾을 수 없습니다/)
      assert.equal(mountPoint.querySelector('button[type="submit"]').disabled, true)
    }
  })
}
