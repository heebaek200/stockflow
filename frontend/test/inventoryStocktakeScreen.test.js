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
const mountPoint = document.getElementById('root')
const ok = data => Response.json({ status: 200, code: 'SUCCESS', message: 'ok', data, errors: [], traceId: 'test' })

async function click(button) {
  assert.ok(button)
  await act(async () => button.click())
}

async function fill(input, value) {
  assert.ok(input)
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(input, value)
    input.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
}

async function mount(context, account, fetchHandler) {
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
  await act(async () => root.render(React.createElement(StocktakesPage, { account, storeId: '21' })))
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
      if (saveCount < 3) return Response.json({ status: 409, code: 'STOCKTAKE_STALE', message: '실사 중 재고가 변경되었습니다.', errors: [], traceId: 'test' }, { status: 409 })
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
  assert.equal(submitted.length, 1)

  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent.includes('최신 재고 확인 후 다시 저장')))
  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))
  assert.equal(submitted.length, 2)
  assert.deepEqual(submitted[1], { itemId: 7, countedQuantity: 7, expectedVersion: 3 })
  assert.deepEqual(movementsQueries, ['2', '2'])
  assert.match(mountPoint.textContent, /최신 현재고: 9 g/)
  assert.equal(input.value, '7')

  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent.includes('최신 재고 확인 후 다시 저장')))
  await act(async () => new Promise(resolve => setTimeout(resolve, 0)))
  assert.equal(submitted.length, 3)
  assert.deepEqual(submitted[2], { itemId: 7, countedQuantity: 7, expectedVersion: 4 })
  assert.match(mountPoint.textContent, /실사를 저장했습니다/)
  assert.match(mountPoint.textContent, /현재고 7 g/)
  assert.match(mountPoint.textContent, /-2 조정/)
  assert.equal(historyQueries, 2)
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
