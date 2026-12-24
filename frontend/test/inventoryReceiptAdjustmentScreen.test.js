import { dialogHarness } from './support/dialogs.js'
import assert from 'node:assert/strict'
import test from 'node:test'
import React, {act} from 'react'
import {JSDOM} from 'jsdom'
import {createServer} from 'vite'

const dom = new JSDOM('<div id="root"></div>', {url: 'https://localhost/stores/21/receipts'})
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
const [{ReceiptsPage}, {signIn}] = await Promise.all([
  vite.ssrLoadModule('/src/pages/receipts/ReceiptsPage.jsx'),
  vite.ssrLoadModule('/src/auth/session.js'),
])
const dialogs = await dialogHarness(vite, window)
const mountPoint = document.getElementById('root')
const ok = data => Response.json({status: 200, code: 'SUCCESS', message: 'ok', data, errors: [], traceId: 'test'})

async function click(target) {
  assert.ok(target)
  await act(async () => target.click())
}

async function fill(input, value) {
  assert.ok(input)
  const select = input instanceof window.HTMLSelectElement
  const prototype = Object.getPrototypeOf(input)
  await act(async () => {
    Object.getOwnPropertyDescriptor(prototype, 'value').set.call(input, value)
    input.dispatchEvent(new window.Event(select ? 'change' : 'input', {bubbles: true}))
  })
}

async function mountReceipt(context, role, handlers, canCorrectReceipt = true) {
  sessionStorage.clear()
  const staff = role === 'STAFF'
  const account = staff
    ? {accountId: 2, role, entitlementActive: true, staffContext: {storeId: 21, canCorrectReceipt}}
    : {accountId: 1, role, ownerContext: {entitlementState: 'ACTIVE'}}
  const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
  const unexpected = []
  context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    if (url === `/api/auth/${staff ? 'staff' : 'owners'}/login`) {
      return ok({accessToken: `test.${token}.test`, expiresIn: 900})
    }
    if (url === '/api/auth/me') return ok(handlers.currentAccount?.() ?? account)
    const method = options.method ?? 'GET'
    const path = new URL(url, window.location.origin).pathname
    if (method === 'GET' && path === '/api/stores/21/items') {
      return ok({items: [{id: 7, name: '원두', baseUnit: 'G', itemKind: 'RAW_MATERIAL'}], totalElements: 1})
    }
    if (method === 'GET' && path === '/api/stores/21/receipts') {
      return ok({items: [{id: 41, receivedAt: '2026-12-15T01:00:00Z', cancelled: handlers.receipt.cancelled,
        items: [{lineId: 51, itemId: 7, quantity: 10, effectiveQuantity: handlers.receipt.effectiveQuantity}]}],
      page: 0, size: 20, totalElements: 1})
    }
    if (method === 'GET' && path === '/api/stores/21/receipts/41') return ok({...handlers.receipt,
      items: [{lineId: 51, itemId: 7, quantity: 10, effectiveQuantity: handlers.receipt.effectiveQuantity}]})
    if (method === 'GET' && path === '/api/stores/21/receipts/42' && handlers.createBody) return ok({
      id: 42, receivedAt: handlers.createBody.receivedAt, cancelled: false,
      items: [{lineId: 52, itemId: 7, quantity: handlers.createBody.items[0].quantity,
        effectiveQuantity: handlers.createBody.items[0].quantity}],
    })
    if (method === 'GET' && path === '/api/stores/21/items/7/stock') {
      return ok({itemId: 7, quantity: handlers.stock.quantity, unit: 'G', version: handlers.stock.version})
    }
    if (method === 'POST' && path === '/api/stores/21/receipts/quantity-check' && handlers.create) {
      handlers.checkBody = JSON.parse(options.body)
      return ok({warnings: []})
    }
    if (method === 'POST' && path === '/api/stores/21/receipts' && handlers.create) {
      handlers.createBody = JSON.parse(options.body)
      return handlers.create()
    }
    if (method === 'POST' && path === '/api/stores/21/receipts/41/lines/51/corrections') {
      handlers.correctionBody = JSON.parse(options.body)
      return handlers.correct()
    }
    if (method === 'POST' && path === '/api/stores/21/receipts/41/cancellations') {
      handlers.cancellationBody = JSON.parse(options.body)
      return handlers.cancel()
    }
    unexpected.push(`${method} ${url}`)
    return Response.json({status: 500, code: 'INTERNAL_ERROR', message: 'unexpected', errors: [], traceId: 'test'}, {status: 500})
  })
  await signIn(staff ? 'staff' : 'owner', {})
  const root = createRoot(mountPoint)
  context.after(async () => {
    await act(async () => root.unmount())
    assert.deepEqual(unexpected, [])
  })
  await act(async () => root.render(dialogs.wrap(React.createElement(ReceiptsPage, {account, storeId: '21'}))))
  await new Promise(resolve => setTimeout(resolve, 0))
}

test('정정 권한 점원은 실입고 수량 정정만 하고 최초 수량과 갱신된 유효 수량을 확인한다', async context => {
  const handlers = {
    receipt: {id: 41, receivedAt: '2026-12-15T01:00:00Z', cancelled: false, effectiveQuantity: 10},
    stock: {quantity: 20, version: 1},
    correct: async () => {
      handlers.receipt.effectiveQuantity = 8
      handlers.stock = {quantity: 18, version: 2}
      return ok({movementIds: [501], stocks: [{itemId: 7, quantity: 18, unit: 'G', version: 2}]})
    },
  }
  await mountReceipt(context, 'STAFF', handlers)
  await click([...mountPoint.querySelectorAll('tbody button')][0])
  await new Promise(resolve => setTimeout(resolve, 0))

  assert.match(mountPoint.textContent, /최초 수량/)
  assert.match(mountPoint.textContent, /유효 수량/)
  assert.match(mountPoint.textContent, /수량 정정/)
  assert.doesNotMatch(mountPoint.textContent, /입고 전체 취소/)
  const summary = [...mountPoint.querySelectorAll('summary')].find(node => node.textContent.includes('수량 정정'))
  await click(summary)
  const form = [...mountPoint.querySelectorAll('form')].find(node => node.textContent.includes('정정 내용 입력'))
  await fill(form.querySelector('input[name="quantity"]'), '8')
  await fill(form.querySelector('textarea[name="reason"]'), '입고 수량 오입력 정정')
  await click([...form.querySelectorAll('button')].find(button => button.type === 'submit'))
  await new Promise(resolve => setTimeout(resolve, 0))

  assert.deepEqual(handlers.correctionBody, {quantity: 8, reason: '입고 수량 오입력 정정'})
  assert.match(mountPoint.textContent, /최초 수량\s*10/)
  assert.match(mountPoint.textContent, /유효 수량\s*8/)
  assert.match(mountPoint.textContent, /현재고[\s\S]*원두 · 18 g/)
  assert.doesNotMatch(mountPoint.textContent, /입고 전체 취소/)
})

test('정정 권한이 없는 점원은 신규 실입고를 저장하고 기존 실입고 상세는 조회만 한다', async context => {
  const handlers = {
    receipt: {id: 41, receivedAt: '2026-12-15T01:00:00Z', cancelled: false, effectiveQuantity: 10},
    stock: {quantity: 20, version: 1},
    create: () => {
      handlers.stock = {quantity: 25, version: 2}
      return Response.json({data: {id: 42, stocks: [{itemId: 7, quantity: 25, unit: 'G', version: 2}]}}, {status: 201})
    },
  }
  await mountReceipt(context, 'STAFF', handlers, false)
  await fill(mountPoint.querySelector('input[name="receivedAt"]'), '2026-12-15T10:05')
  await fill(mountPoint.querySelector('select[name="items[0].itemId"]'), '7')
  await fill(mountPoint.querySelector('input[name="items[0].quantity"]'), '5')
  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent === '실입고 저장'))
  assert.deepEqual(handlers.checkBody, {items: [{itemId: 7, quantity: 5}]})
  assert.equal(handlers.createBody, undefined)
  await dialogs.accept('저장')

  assert.deepEqual(handlers.createBody, {receivedAt: '2026-12-15T10:05:00+09:00', items: [{itemId: 7, quantity: 5}]})
  assert.match(mountPoint.textContent, /실입고를 저장했습니다/)
  assert.match(mountPoint.textContent, /처리 후 현재고[\s\S]*25/)
  assert.match(mountPoint.textContent, /유효 수량\s*5/)
  assert.doesNotMatch(mountPoint.textContent, /수량 정정|입고 전체 취소/)

  await click(mountPoint.querySelector('tbody button'))
  await new Promise(resolve => setTimeout(resolve, 0))

  assert.match(mountPoint.textContent, /유효 수량\s*10/)
  assert.doesNotMatch(mountPoint.textContent, /수량 정정|입고 전체 취소/)
})

test('점주는 실입고 전체 취소 사유와 취소 상태·0 유효 수량을 확인한다', async context => {
  const handlers = {
    receipt: {id: 41, receivedAt: '2026-12-15T01:00:00Z', cancelled: false, effectiveQuantity: 10},
    stock: {quantity: 20, version: 1},
    cancel: async () => {
      handlers.receipt.cancelled = true
      handlers.receipt.effectiveQuantity = 0
      handlers.stock = {quantity: 10, version: 2}
      return ok({movementIds: [502], stocks: [{itemId: 7, quantity: 10, unit: 'G', version: 2}]})
    },
  }
  await mountReceipt(context, 'OWNER', handlers)
  await click([...mountPoint.querySelectorAll('tbody button')][0])
  await new Promise(resolve => setTimeout(resolve, 0))
  const summary = [...mountPoint.querySelectorAll('summary')].find(node => node.textContent.includes('입고 전체 취소'))
  await click(summary)
  const form = [...mountPoint.querySelectorAll('form')].find(node => node.textContent.includes('취소 사유 입력'))
  await fill(form.querySelector('textarea[name="reason"]'), '중복 입고 취소')
  await click([...form.querySelectorAll('button')].find(button => button.type === 'submit'))
  await new Promise(resolve => setTimeout(resolve, 0))

  assert.deepEqual(handlers.cancellationBody, {reason: '중복 입고 취소'})
  assert.match(mountPoint.textContent, /취소됨/)
  assert.match(mountPoint.textContent, /최초 수량\s*10/)
  assert.match(mountPoint.textContent, /유효 수량\s*0/)
  assert.match(mountPoint.textContent, /입고 전체 취소 사유[\s\S]*중복 입고 취소/)
  assert.doesNotMatch(mountPoint.textContent, /정정 내용 입력/)
})

test('재고 부족으로 입고 취소가 거절되면 현재 상태와 사유를 유지하고 최신 상태를 다시 읽는다', async context => {
  const handlers = {
    receipt: {id: 41, receivedAt: '2026-12-15T01:00:00Z', cancelled: false, effectiveQuantity: 10},
    stock: {quantity: 3, version: 4},
    cancel: async () => Response.json({status: 409, code: 'INSUFFICIENT_STOCK',
      message: '현재고가 부족하여 입고를 취소할 수 없습니다.', errors: [], traceId: 'test'}, {status: 409}),
  }
  await mountReceipt(context, 'OWNER', handlers)
  await click([...mountPoint.querySelectorAll('tbody button')][0])
  await new Promise(resolve => setTimeout(resolve, 0))
  await click([...mountPoint.querySelectorAll('summary')].find(node => node.textContent.includes('입고 전체 취소')))
  let form = [...mountPoint.querySelectorAll('form')].find(node => node.textContent.includes('취소 사유 입력'))
  const reason = '입고 취소 재고 부족 재현'
  await fill(form.querySelector('textarea[name="reason"]'), reason)
  await click([...form.querySelectorAll('button')].find(button => button.type === 'submit'))

  assert.match(mountPoint.textContent, /현재고가 부족하여 입고를 취소할 수 없습니다/)
  assert.equal(form.querySelector('textarea[name="reason"]').value, reason)
  assert.match(mountPoint.textContent, /유효 수량\s*10/)
  assert.doesNotMatch(mountPoint.textContent, /취소됨/)

  await click([...mountPoint.querySelectorAll('button')].find(button => button.textContent === '최신 상태 다시 조회'))
  await new Promise(resolve => setTimeout(resolve, 0))
  form = [...mountPoint.querySelectorAll('form')].find(node => node.textContent.includes('취소 사유 입력'))
  assert.ok(form)
  assert.equal(form.querySelector('textarea[name="reason"]').value, reason)
  assert.match(mountPoint.textContent, /유효 수량\s*10/)
  assert.match(mountPoint.textContent, /현재고[\s\S]*원두 · 3 g/)
  assert.doesNotMatch(mountPoint.textContent, /취소됨/)
})

for (const action of ['correction', 'cancellation']) {
  test(`실입고 ${action === 'correction' ? '정정' : '취소'} 중 만료되면 결제 안내와 추적 ID를 표시하고 입력·재저장을 막는다`, async context => {
    const handlers = {
      receipt: {id: 41, receivedAt: '2026-12-15T01:00:00Z', cancelled: false, effectiveQuantity: 10},
      stock: {quantity: 20, version: 1},
    }
    const rejectForExpiredEntitlement = async () => {
      handlers.currentAccount = () => ({accountId: 1, role: 'OWNER', ownerContext: {entitlementState: 'INACTIVE'}})
      return Response.json({code: 'ENTITLEMENT_REQUIRED', message: '이용권을 확인해 주세요.',
        traceId: `qa-receipt-${action}`}, {status: 403})
    }
    handlers.correct = rejectForExpiredEntitlement
    handlers.cancel = rejectForExpiredEntitlement
    await mountReceipt(context, 'OWNER', handlers)
    await click(mountPoint.querySelector('tbody button'))
    await new Promise(resolve => setTimeout(resolve, 0))

    const label = action === 'correction' ? '수량 정정' : '입고 전체 취소'
    await click([...mountPoint.querySelectorAll('summary')].find(node => node.textContent.includes(label)))
    const formTitle = action === 'correction' ? '정정 내용 입력' : '취소 사유 입력'
    const form = [...mountPoint.querySelectorAll('form')].find(node => node.textContent.includes(formTitle))
    if (action === 'correction') await fill(form.querySelector('input[name="quantity"]'), '8')
    await fill(form.querySelector('textarea[name="reason"]'), '이용권 만료 재현')
    await click(form.querySelector('button[type="submit"]'))
    await new Promise(resolve => setTimeout(resolve, 0))

    assert.match(form.textContent, /이용권이 만료되어/)
    assert.equal(form.querySelector('a[href="/billing"]')?.textContent, '결제·환불로 이동')
    assert.ok(form.textContent.includes(`qa-receipt-${action}`))
    assert.equal(form.querySelector('textarea[name="reason"]').disabled, true)
    assert.equal(form.querySelector('button[type="submit"]').disabled, true)
    if (action === 'correction') {
      assert.equal(form.querySelector('input[name="quantity"]').value, '8')
      assert.equal(form.querySelector('input[name="quantity"]').disabled, true)
    }
  })
}
