import assert from 'node:assert/strict'
import test from 'node:test'
import React, {act} from 'react'
import {JSDOM} from 'jsdom'
import {createServer} from 'vite'

const dom = new JSDOM('<div id="root"></div>', {url: 'https://localhost/sales'})
const {window} = dom
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, {configurable: true, value: name === 'window' ? window : window[name]})
}
Object.defineProperty(globalThis, 'navigator', {
  configurable: true,
  value: {userAgent: window.navigator.userAgent, locks: {request: (_name, callback) => callback()}},
})
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true

const {createRoot} = await import('react-dom/client')
const vite = await createServer({server: {middlewareMode: true, ws: false, hmr: false}, appType: 'custom'})
test.after(async () => { await vite.close(); window.close() })

const [{StockDeductionPage}, {signIn}] = await Promise.all([
  vite.ssrLoadModule('/src/pages/inventory/StockDeductionPage.jsx'),
  vite.ssrLoadModule('/src/auth/session.js'),
])
const mountPoint = document.getElementById('root')
const account = {accountId: 1, role: 'OWNER', ownerContext: {entitlementState: 'ACTIVE'}}
const ok = data => Response.json({status: 200, code: 'SUCCESS', message: 'ok', data, errors: [], traceId: 'test'})

async function clickButton(button) {
  assert.ok(button)
  await act(async () => button.click())
}

async function fill(input, value) {
  assert.ok(input)
  const prototype = input instanceof window.HTMLTextAreaElement ? window.HTMLTextAreaElement : window.HTMLInputElement
  await act(async () => {
    Object.getOwnPropertyDescriptor(prototype.prototype, 'value').set.call(input, value)
    input.dispatchEvent(new window.Event('input', {bubbles: true}))
  })
}

test('늦은 이전 판매 정정 성공은 현재 판매 폼의 입력과 오류를 초기화하지 않는다', async context => {
  const firstCorrection = Promise.withResolvers()
  const correctionBodies = []
  const unexpected = []
  sessionStorage.clear()
  const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
  context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    const method = options.method ?? 'GET'
    if (url === '/api/auth/owners/login') return ok({accessToken: `test.${token}.test`, expiresIn: 900})
    if (url === '/api/auth/me') return ok(account)
    const path = new URL(url, window.location.origin).pathname
    if (method === 'GET' && path === '/api/stores/21/items') {
      return ok({items: [{id: 7, name: '테스트 품목', itemKind: 'RETAIL', baseUnit: 'EA', defaultSaleUnitPrice: 1500}], totalElements: 1})
    }
    if (method === 'GET' && path === '/api/stores/21/items/7/stock') {
      return ok({itemId: 7, quantity: 20, unit: 'EA', version: 1})
    }
    if (method === 'GET' && path === '/api/stores/21/sales') {
      return ok({page: 0, size: 20, totalElements: 2, items: [
        {id: 31, soldAt: '2026-12-15T01:00:00Z', itemId: 7, effectiveQuantity: 2, effectiveAmount: 2000},
        {id: 32, soldAt: '2026-12-15T01:01:00Z', itemId: 7, effectiveQuantity: 5, effectiveAmount: 7500},
      ]})
    }
    if (method === 'GET' && (path === '/api/stores/21/sales/31' || path === '/api/stores/21/sales/32')) {
      const id = Number(path.split('/').at(-1))
      return ok({id, soldAt: '2026-12-15T01:00:00Z', itemId: 7,
        quantity: id === 31 ? 2 : 5, amount: id === 31 ? 2000 : 7500,
        effectiveQuantity: id === 31 ? 2 : 5, effectiveAmount: id === 31 ? 2000 : 7500, cancelled: false})
    }
    if (method === 'POST' && path.endsWith('/sales/31/corrections')) {
      correctionBodies.push({saleId: 31, ...JSON.parse(options.body)})
      return firstCorrection.promise
    }
    if (method === 'POST' && path.endsWith('/sales/32/corrections')) {
      correctionBodies.push({saleId: 32, ...JSON.parse(options.body)})
      return Response.json({status: 409, code: 'INSUFFICIENT_STOCK', message: '재고가 부족합니다.', errors: [], traceId: 'test'}, {status: 409})
    }
    unexpected.push(`${method} ${url}`)
    return Response.json({status: 500, code: 'INTERNAL_ERROR', message: 'unexpected', errors: [], traceId: 'test'}, {status: 500})
  })

  await signIn('owner', {})
  const root = createRoot(mountPoint)
  context.after(async () => {
    await act(async () => root.unmount())
    assert.deepEqual(unexpected, [])
  })
  await act(async () => root.render(React.createElement(StockDeductionPage, {account, storeId: '21', mode: 'sale'})))
  await new Promise(resolve => setTimeout(resolve, 0))

  const detailButtons = () => [...mountPoint.querySelectorAll('tbody button')]
  await clickButton(detailButtons()[0])
  await new Promise(resolve => setTimeout(resolve, 0))
  const sale31Form = [...mountPoint.querySelectorAll('form')].find(form => form.textContent.includes('판매 정정'))
  await fill(sale31Form.querySelector('input[name="quantity"]'), '3')
  await fill(sale31Form.querySelector('input[name="amount"]'), '3000')
  await fill(sale31Form.querySelector('textarea[name="reason"]'), '31번 지연 성공')
  await clickButton([...sale31Form.querySelectorAll('button')].find(button => button.type === 'submit'))

  await clickButton(detailButtons()[1])
  await new Promise(resolve => setTimeout(resolve, 0))
  const sale32Form = [...mountPoint.querySelectorAll('form')].find(form => form.textContent.includes('판매 정정'))
  await fill(sale32Form.querySelector('input[name="quantity"]'), '30')
  await fill(sale32Form.querySelector('input[name="amount"]'), '45000')
  await fill(sale32Form.querySelector('textarea[name="reason"]'), '32번 재고 부족 테스트')
  await clickButton([...sale32Form.querySelectorAll('button')].find(button => button.type === 'submit'))

  assert.match(mountPoint.textContent, /재고가 부족합니다/)
  assert.equal(sale32Form.querySelector('input[name="quantity"]').value, '30')
  assert.equal(sale32Form.querySelector('input[name="amount"]').value, '45000')
  assert.equal(sale32Form.querySelector('textarea[name="reason"]').value, '32번 재고 부족 테스트')

  await act(async () => firstCorrection.resolve(ok({movementIds: [501], stocks: [{itemId: 7, quantity: 21, unit: 'EA', version: 3}]})))

  assert.match(mountPoint.textContent, /판매 상세 #32/)
  assert.match(mountPoint.textContent, /재고가 부족합니다/)
  assert.equal(sale32Form.querySelector('input[name="quantity"]').value, '30')
  assert.equal(sale32Form.querySelector('input[name="amount"]').value, '45000')
  assert.equal(sale32Form.querySelector('textarea[name="reason"]').value, '32번 재고 부족 테스트')
  assert.deepEqual(correctionBodies.map(({saleId, quantity, amount, reason}) => ({saleId, quantity, amount, reason})), [
    {saleId: 31, quantity: 3, amount: 3000, reason: '31번 지연 성공'},
    {saleId: 32, quantity: 30, amount: 45000, reason: '32번 재고 부족 테스트'},
  ])
})

test('취소로 갱신된 현재고는 늦게 도착한 오래된 신규 판매 응답으로 되돌아가지 않는다', async context => {
  const delayedSale = Promise.withResolvers()
  const delayedStockRefresh = Promise.withResolvers()
  const unexpected = []
  let stockReads = 0
  sessionStorage.clear()
  const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
  context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    const method = options.method ?? 'GET'
    if (url === '/api/auth/owners/login') return ok({accessToken: `test.${token}.test`, expiresIn: 900})
    if (url === '/api/auth/me') return ok(account)
    const path = new URL(url, window.location.origin).pathname
    if (method === 'GET' && path === '/api/stores/21/items') {
      return ok({items: [{id: 7, name: '테스트 품목', itemKind: 'RETAIL', baseUnit: 'EA', defaultSaleUnitPrice: 1500}], totalElements: 1})
    }
    if (method === 'GET' && path === '/api/stores/21/items/7/stock') {
      stockReads += 1
      return stockReads === 1
        ? ok({itemId: 7, quantity: 8, unit: 'EA', version: 1})
        : delayedStockRefresh.promise
    }
    if (method === 'GET' && path === '/api/stores/21/sales') {
      return ok({page: 0, size: 20, totalElements: 1, items: [
        {id: 18, soldAt: '2026-12-15T01:00:00Z', itemId: 7, effectiveQuantity: 2, effectiveAmount: 2000},
      ]})
    }
    if (method === 'GET' && path === '/api/stores/21/sales/18') {
      return ok({id: 18, soldAt: '2026-12-15T01:00:00Z', itemId: 7, quantity: 2, amount: 2000,
        effectiveQuantity: 2, effectiveAmount: 2000, cancelled: false})
    }
    if (method === 'POST' && path === '/api/stores/21/sales') return delayedSale.promise
    if (method === 'POST' && path === '/api/stores/21/sales/18/cancellations') {
      return ok({movementIds: [502], stocks: [{itemId: 7, quantity: 9, unit: 'EA', version: 3}]})
    }
    unexpected.push(`${method} ${url}`)
    return Response.json({status: 500, code: 'INTERNAL_ERROR', message: 'unexpected', errors: [], traceId: 'test'}, {status: 500})
  })

  await signIn('owner', {})
  const root = createRoot(mountPoint)
  context.after(async () => {
    await act(async () => root.unmount())
    assert.deepEqual(unexpected, [])
  })
  await act(async () => root.render(React.createElement(StockDeductionPage, {account, storeId: '21', mode: 'sale'})))
  await new Promise(resolve => setTimeout(resolve, 0))

  await fill(mountPoint.querySelector('input[name="quantity"]'), '1')
  await clickButton([...mountPoint.querySelectorAll('button')].find(button => button.textContent === '판매 저장'))

  await clickButton([...mountPoint.querySelectorAll('tbody button')][0])
  await new Promise(resolve => setTimeout(resolve, 0))
  const cancelForm = [...mountPoint.querySelectorAll('form')].find(form => form.textContent.includes('판매 취소'))
  await fill(cancelForm.querySelector('textarea[name="reason"]'), '기존 판매 취소')
  await clickButton([...cancelForm.querySelectorAll('button')].find(button => button.type === 'submit'))

  assert.match(mountPoint.textContent, /판매 상세 #18/)
  assert.match(mountPoint.textContent, /현재고.*9 개/s)
  await new Promise(resolve => setTimeout(resolve, 0))
  assert.equal(stockReads, 2)
  await act(async () => delayedSale.resolve(ok({id: 99, stock: {itemId: 7, quantity: 7, unit: 'EA', version: 2}})))
  await act(async () => delayedStockRefresh.resolve(ok({itemId: 7, quantity: 7, unit: 'EA', version: 2})))

  assert.equal((mountPoint.textContent.match(/9 개/g) ?? []).length, 2)
  assert.match(mountPoint.textContent, /현재고.*9 개/s)
  assert.doesNotMatch(mountPoint.textContent, /현재고.*7 개/s)
})

test('늦은 신규 판매 응답은 다른 품목의 판매 상세 현재고 목록에 추가되지 않는다', async context => {
  const delayedAppleSale = Promise.withResolvers()
  const unexpected = []
  sessionStorage.clear()
  const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
  context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    const method = options.method ?? 'GET'
    if (url === '/api/auth/owners/login') return ok({accessToken: `test.${token}.test`, expiresIn: 900})
    if (url === '/api/auth/me') return ok(account)
    const path = new URL(url, window.location.origin).pathname
    if (method === 'GET' && path === '/api/stores/21/items') {
      return ok({items: [
        {id: 7, name: '사과', itemKind: 'RETAIL', baseUnit: 'EA', defaultSaleUnitPrice: 1000},
        {id: 8, name: '배', itemKind: 'RETAIL', baseUnit: 'EA', defaultSaleUnitPrice: 1500},
      ], totalElements: 2})
    }
    if (method === 'GET' && path.endsWith('/items/7/stock')) return ok({itemId: 7, quantity: 8, unit: 'EA', version: 1})
    if (method === 'GET' && path.endsWith('/items/8/stock')) return ok({itemId: 8, quantity: 20, unit: 'EA', version: 2})
    if (method === 'GET' && path === '/api/stores/21/sales') {
      return ok({page: 0, size: 20, totalElements: 2, items: [
        {id: 31, soldAt: '2026-12-15T01:00:00Z', itemId: 7, effectiveQuantity: 2, effectiveAmount: 2000},
        {id: 32, soldAt: '2026-12-15T01:01:00Z', itemId: 8, effectiveQuantity: 2, effectiveAmount: 3000},
      ]})
    }
    if (method === 'GET' && (path.endsWith('/sales/31') || path.endsWith('/sales/32'))) {
      const apple = path.endsWith('/sales/31')
      return ok({id: apple ? 31 : 32, soldAt: '2026-12-15T01:00:00Z', itemId: apple ? 7 : 8,
        quantity: 2, amount: apple ? 2000 : 3000, effectiveQuantity: 2,
        effectiveAmount: apple ? 2000 : 3000, cancelled: false})
    }
    if (method === 'POST' && path === '/api/stores/21/sales') return delayedAppleSale.promise
    if (method === 'POST' && path.endsWith('/sales/32/cancellations')) {
      return ok({movementIds: [503], stocks: [{itemId: 8, quantity: 22, unit: 'EA', version: 3}]})
    }
    unexpected.push(`${method} ${url}`)
    return Response.json({status: 500, code: 'INTERNAL_ERROR', message: 'unexpected', errors: [], traceId: 'test'}, {status: 500})
  })

  await signIn('owner', {})
  const root = createRoot(mountPoint)
  context.after(async () => {
    await act(async () => root.unmount())
    assert.deepEqual(unexpected, [])
  })
  await act(async () => root.render(React.createElement(StockDeductionPage, {account, storeId: '21', mode: 'sale'})))
  await new Promise(resolve => setTimeout(resolve, 0))

  await fill(mountPoint.querySelector('input[name="quantity"]'), '1')
  await clickButton([...mountPoint.querySelectorAll('button')].find(button => button.textContent === '판매 저장'))
  await clickButton([...mountPoint.querySelectorAll('tbody button')][0])
  await new Promise(resolve => setTimeout(resolve, 0))
  await clickButton([...mountPoint.querySelectorAll('tbody button')][1])
  await new Promise(resolve => setTimeout(resolve, 0))
  const cancelForm = [...mountPoint.querySelectorAll('form')].find(form => form.textContent.includes('판매 취소'))
  await fill(cancelForm.querySelector('textarea[name="reason"]'), '배 판매 취소')
  await clickButton([...cancelForm.querySelectorAll('button')].find(button => button.type === 'submit'))
  assert.match(mountPoint.textContent, /배 · 22 개/)

  await act(async () => delayedAppleSale.resolve(ok({id: 99, stock: {itemId: 7, quantity: 7, unit: 'EA', version: 2}})))
  assert.match(mountPoint.textContent, /판매 상세 #32/)
  assert.match(mountPoint.textContent, /배 · 22 개/)
  assert.doesNotMatch(mountPoint.textContent, /사과 · 7 개/)
})
