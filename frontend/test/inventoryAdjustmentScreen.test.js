import { dialogHarness } from './support/dialogs.js'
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
const dialogs = await dialogHarness(vite, window)
const mountPoint = document.getElementById('root')
const account = {accountId: 1, role: 'OWNER', ownerContext: {entitlementState: 'ACTIVE'}}
const ok = data => Response.json({status: 200, code: 'SUCCESS', message: 'ok', data, errors: [], traceId: 'test'})

async function clickButton(button) {
  assert.ok(button)
  const save = button.textContent === '판매 저장'
  await act(async () => button.click())
  if (save) await dialogs.accept('저장')
}

for (const mode of ['sale', 'issue']) test(`${mode === 'sale' ? '판매' : '출고'} 저장 중 이용권 만료를 받으면 결제 안내를 표시하고 추가 저장을 막는다`, async context => {
  sessionStorage.clear()
  const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
  let writes = 0
  context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    const method = options.method ?? 'GET'
    if (url === '/api/auth/owners/login') return ok({accessToken: `test.${token}.test`, expiresIn: 900})
    if (url === '/api/auth/me') return ok(account)
    const path = new URL(url, window.location.origin).pathname
    if (method === 'GET' && path === '/api/stores/21/items') return ok({items: [
      {id: 7, name: '테스트 품목', itemKind: mode === 'sale' ? 'RETAIL' : 'INGREDIENT', baseUnit: 'EA', defaultSaleUnitPrice: 1000},
    ], totalElements: 1})
    if (method === 'GET' && path === '/api/stores/21/items/7/stock') return ok({itemId: 7, quantity: 10, unit: 'EA', version: 1})
    if (method === 'GET' && path === '/api/stores/21/items/7/stock/movements') return ok({ stock: { itemId: 7, quantity: 10, unit: 'EA', version: 1 }, items: [] })
    if (method === 'GET' && path === '/api/stores/21/sales') return ok({page: 0, size: 20, totalElements: 0, items: []})
    if (method === 'POST' && path === `/api/stores/21/${mode === 'sale' ? 'sales' : 'issues'}`) {
      writes++
      return Response.json({code: 'ENTITLEMENT_REQUIRED', message: '이용권을 확인해 주세요.', traceId: 'qa-write-denied'}, {status: 403})
    }
    return Response.json({code: 'INTERNAL_ERROR', message: `unexpected ${method} ${path}`}, {status: 500})
  })
  await signIn('owner', {})
  const root = createRoot(mountPoint)
  context.after(async () => act(async () => root.unmount()))
  await act(async () => root.render(dialogs.wrap(React.createElement(StockDeductionPage, {account, storeId: '21', mode}))))
  await new Promise(resolve => setTimeout(resolve, 0))
  await clickButton([...mountPoint.querySelectorAll('button')].find(button => button.textContent === `${mode === 'sale' ? '판매' : '출고'} 저장`))
  if (mode === 'issue') await dialogs.accept('저장')
  assert.match(mountPoint.textContent, /이용권 상태를 확인할 수 없어/)
  assert.equal(mountPoint.querySelector('a[href="/billing"]')?.textContent, '결제·환불로 이동')
  assert.match(mountPoint.textContent, /qa-write-denied/)
  assert.equal(mountPoint.querySelectorAll('[role="alert"]').length, 0,
    [...mountPoint.querySelectorAll('[role="alert"]')].map(node => node.textContent).join(' | '))
  assert.equal([...mountPoint.querySelectorAll('button')].some(button => button.textContent === `${mode === 'sale' ? '판매' : '출고'} 저장`), false)
  await act(async () => mountPoint.querySelector('form').requestSubmit())
  assert.equal(writes, 1)
})

async function fill(input, value) {
  assert.ok(input)
  const prototype = input instanceof window.HTMLTextAreaElement ? window.HTMLTextAreaElement : window.HTMLInputElement
  await act(async () => {
    Object.getOwnPropertyDescriptor(prototype.prototype, 'value').set.call(input, value)
    input.dispatchEvent(new window.Event('input', {bubbles: true}))
  })
}

async function mountEntry(context, {mode, unit = 'EA', initial = 100, staff = false, check, read, rejectSave, expireOnCheck = false}) {
  sessionStorage.clear()
  const actor = staff ? {accountId: 2, role: 'STAFF', entitlementActive: true, staffContext: {storeId: 21}} : account
  const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
  const stock = {itemId: 7, quantity: initial, unit, version: 1}
  const checks = []
  const saves = []
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    const path = new URL(url, window.location.origin).pathname
    if (path.endsWith('/login')) return ok({accessToken: `test.${token}.test`, expiresIn: 900})
    if (path === '/api/auth/me') {
      if (!expireOnCheck || !checks.length) return ok(actor)
      return ok(staff ? {...actor, entitlementActive: false} : {...actor, ownerContext: {entitlementState: 'INACTIVE'}})
    }
    if (path.endsWith('/items')) {
      return ok({items: [{id: 7, name: '쿠키', itemKind: 'RETAIL', baseUnit: unit}], totalElements: 1})
    }
    if (path.endsWith('/stock')) return read ? read(stock) : ok(stock)
    if (options.method === 'POST' && path === '/api/stores/21/sales/quantity-check') {
      checks.push(JSON.parse(options.body))
      return check ? check() : ok({warning: false})
    }
    if (options.method === 'POST' && path === '/api/stores/21/' + (mode === 'sale' ? 'sales' : 'issues')) {
      const body = JSON.parse(options.body)
      saves.push({body, key: options.headers['Idempotency-Key']})
      if (rejectSave) return rejectSave()
      stock.quantity -= body.quantity
      stock.version++
      return ok({id: 35, stock})
    }
    return ok({stock, items: [], totalElements: 0, page: 0, size: 20})
  })
  await signIn(staff ? 'staff' : 'owner', {})
  const root = createRoot(mountPoint)
  context.after(async () => { await act(async () => root.unmount()) })
  await act(async () => root.render(dialogs.wrap(
    React.createElement(StockDeductionPage, {account: actor, storeId: '21', mode}))))
  const form = mountPoint.querySelector('[name="quantity"]').form
  const submit = () => act(async () => form.requestSubmit())
  const message = () => mountPoint.querySelector('dialog[open]')?.textContent
  return {form, submit, message, stock, checks, saves}
}

for (const staff of [false, true]) {
  test(`EA 판매 경고에서 ${staff ? '점원은 입력량만' : '점주는 중앙값과 배수까지'} 확인하고 수정 후 한 번 저장한다`, async context => {
    const {form, submit, message, checks, saves} = await mountEntry(context, {
      mode: 'sale', staff, check: () => ok(staff ? {warning: true} : {warning: true, medianQuantity: 2.5, multiple: 5.2}),
    })
    await fill(form.elements.quantity, '13')
    await fill(form.elements.amount, '13000')
    await act(async () => { form.requestSubmit(); form.requestSubmit() })
    assert.deepEqual(checks, [{itemId: 7, quantity: 13}])
    assert.match(message(), /평소보다 많은 판매 수량/)
    assert.match(message(), /13개/)
    if (staff) assert.doesNotMatch(message(), /평소 판매량|평소 대비|2\.5개|5\.2배|NaN/)
    else assert.match(message(), /평소 판매량 2\.5개.*평소 대비 5\.2배/)
    await dialogs.accept('수량 수정')
    assert.equal(saves.length, 0)
    assert.equal(form.elements.quantity.value, '13')
    assert.equal(form.elements.amount.value, '13000')
    await submit()
    assert.equal(checks.length, 2)
    await dialogs.accept('그대로 저장')
    assert.equal(saves.length, 1)
    assert.match(saves[0].key, /^[0-9a-f-]{36}$/)
    assert.equal(message(), undefined)
  })
}

for (const [unit, quantity] of [['EA', 9], ['G', 20], ['ML', 20]]) {
  test(`판매 ${quantity}${unit}는 이력 비교 없이 일반 확인한다`, async context => {
    const {form, submit, message, checks} = await mountEntry(context, {mode: 'sale', unit})
    await fill(form.elements.quantity, String(quantity))
    await submit()
    assert.match(message(), /판매 저장 확인/)
    assert.deepEqual(checks, [])
    await dialogs.accept('취소')
  })
}

for (const [initial, quantity, warning] of [
  [100, 49, '일반'], [100, 50, '상당량'], [100, 100, '모두 소진'],
  [3, 1, '일반'], [2, 1, '상당량'], [1, 1, '모두 소진'],
]) {
  test(`폐기·분실 ${initial}개 중 ${quantity}개는 ${warning} 확인 후 한 번 차감한다`, async context => {
    const {form, submit, message, checks, saves, stock} = await mountEntry(context, {mode: 'issue', initial})
    await fill(form.elements.quantity, String(quantity))
    await clickButton(form.elements.loss)
    await submit()
    if (warning === '일반') assert.doesNotMatch(message(), /감소율|상당량|모두 소진/)
    else assert.match(message(), new RegExp(warning))
    await dialogs.accept(warning === '일반' ? '저장' : '그대로 저장')
    assert.equal(saves.length, 1)
    assert.equal(stock.quantity, initial - quantity)
    assert.deepEqual(checks, [])
    if (quantity === initial) assert.match(mountPoint.textContent, /현재고가 없습니다/)
  })
}

test('점원에게 폐기 감소율을 표시하고 소비 출고로 변경하면 경고하지 않는다', async context => {
  const {form, submit, message, saves} = await mountEntry(context, {mode: 'issue', staff: true, unit: 'G', initial: 3000})
  await fill(form.elements.quantity, '2500')
  await clickButton(form.elements.loss)
  await submit()
  assert.match(message(), /500g.*3,000g.*83\.3%/)
  await dialogs.accept('수량 수정')
  assert.equal(saves.length, 0)
  assert.equal(form.elements.quantity.value, '2500')
  await clickButton(form.elements.loss)
  await submit()
  assert.doesNotMatch(message(), /감소율|상당량/)
  await dialogs.accept('저장')
  assert.equal(saves[0].body.loss, false)
})

for (const [mode, loss] of [['sale', false], ['issue', false], ['issue', true]]) {
  test(`${mode} loss=${loss} 재고 0과 초과 차감을 차단하고 재조회 후 저장을 허용한다`, async context => {
    const {form, stock, submit, message, checks, saves} = await mountEntry(context, {mode, initial: 0})
    if (loss) await clickButton(form.elements.loss)
    assert.match(form.textContent, /현재고가 없습니다/)
    assert.equal(form.querySelector('[type="submit"]').disabled, true)
    await fill(form.elements.quantity, '101')
    await submit()
    assert.equal(message(), undefined)
    stock.quantity = 100
    stock.version++
    await clickButton([...form.querySelectorAll('button')].find(node => node.textContent === '현재고 다시 조회'))
    assert.match(form.textContent, /현재고보다 많은 수량/)
    await submit()
    assert.equal(message(), undefined)
    assert.deepEqual(checks, [])
    assert.deepEqual(saves, [])
    await fill(form.elements.quantity, '1')
    await submit()
    await dialogs.accept('저장')
    assert.equal(saves.length, 1)
  })
}

test('현재고 조회 실패는 재고 없음으로 표시하지 않고 저장을 차단한다', async context => {
  const {form, message, submit, saves} = await mountEntry(context, {
    mode: 'sale', read() { throw new TypeError('연결 끊김') },
  })
  assert.match(form.textContent, /조회 실패/)
  assert.doesNotMatch(form.textContent, /현재고가 없습니다/)
  assert.equal(form.querySelector('[type="submit"]').disabled, true)
  await submit()
  assert.equal(message(), undefined)
  assert.deepEqual(saves, [])
})

test('판매 비교 조회만 실패하면 안내 후 유효한 판매를 저장한다', async context => {
  const {form, message, submit, saves} = await mountEntry(context, {
    mode: 'sale', check() { throw new TypeError('연결 끊김') },
  })
  await fill(form.elements.quantity, '10')
  await submit()
  assert.match(message(), /비교할 수 없습니다/)
  assert.equal(saves.length, 0)
  await dialogs.accept('저장')
  assert.equal(saves.length, 1)
})

for (const [staff, code] of [[false, 'ENTITLEMENT_REQUIRED'], [true, 'ENTITLEMENT_REQUIRED'], [true, 'ACCESS_DENIED']]) {
  test(`판매 비교 거절 ${staff ? '점원' : '점주'} ${code} 안내 후 입력을 유지하고 재제출을 막는다`, async context => {
    const {form, submit, message, checks, saves} = await mountEntry(context, {
      mode: 'sale', staff, expireOnCheck: code === 'ENTITLEMENT_REQUIRED',
      check: () => Response.json({code, message: '거절', traceId: 'qa-sale-check'}, {status: 403}),
    })
    await fill(form.elements.quantity, '20')
    await fill(form.elements.amount, '12000')
    await submit()
    assert.equal(message(), undefined)
    assert.match(mountPoint.textContent, /qa-sale-check/)
    assert.match(mountPoint.textContent, code === 'ACCESS_DENIED' ? /권한이 없습니다/ : staff ? /점주에게/ : /이용권이 만료되어/)
    assert.equal(Boolean(mountPoint.querySelector('a[href="/billing"]')), !staff)
    assert.equal(form.elements.quantity.value, '20')
    assert.equal(form.elements.amount.value, '12000')
    assert.equal(form.elements.quantity.disabled, true)
    await submit()
    assert.equal(checks.length, 1)
    assert.deepEqual(saves, [])
  })
}

for (const mode of ['sale', 'issue']) {
  test(`${mode} 저장 직전 재고 부족으로 거절되면 입력을 보존하고 재확인 잠금을 해제한다`, async context => {
    const {form, submit, saves} = await mountEntry(context, {
      mode, rejectSave: () => Response.json({
        status: 409, code: 'INSUFFICIENT_STOCK', message: '재고가 부족합니다.', errors: [], traceId: 'test',
      }, {status: 409}),
    })
    await fill(form.elements.quantity, '50')
    if (mode === 'issue') await clickButton(form.elements.loss)
    await submit()
    await dialogs.accept(mode === 'issue' ? '그대로 저장' : '저장')
    assert.equal(saves.length, 1)
    assert.equal(form.elements.quantity.value, '50')
    assert.equal(form.elements.quantity.disabled, false)
    assert.match(mountPoint.textContent, /현재고 다시 조회/)
    assert.doesNotMatch(mountPoint.textContent, /같은 요청 다시 확인/)
  })
}

for (const [mode, initial, quantity] of [
  ['sale', 100, 10], ['sale', 10, 7], ['issue', 100, 10], ['issue', 10, 7],
  ['sale', 10, 10], ['issue', 1, 1],
]) {
  test(`${mode} ${initial}개 중 ${quantity}개 차감 후 응답 유실 시 예상 재고를 숨기고 최초 요청으로 재확인한다`, async context => {
    sessionStorage.clear()
    const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
    const requests = []
    const endpoint = mode === 'sale' ? '/sales' : '/issues'
    let checks = 0
    const stock = {itemId: 7, quantity: initial, unit: 'EA', version: 1}
    context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
      if (url === '/api/auth/owners/login') return ok({accessToken: `test.${token}.test`, expiresIn: 900})
      if (url === '/api/auth/me') return ok(account)
      const path = new URL(url, window.location.origin).pathname
      if (path.endsWith('/items')) {
        return ok({items: [{id: 7, name: '쿠키', itemKind: 'RETAIL', baseUnit: 'EA'}], totalElements: 1})
      }
      if (path.endsWith('/stock')) return ok(stock)
      if (path.endsWith('/sales/quantity-check')) {
        checks++
        return ok({warning: false})
      }
      if (options.method === 'POST' && path.endsWith(endpoint)) {
        requests.push({key: options.headers['Idempotency-Key'], body: options.body})
        if (requests.length === 1) Object.assign(stock, {quantity: initial - quantity, version: 2})
        if (requests.length < 3) throw new TypeError('연결 끊김')
        return ok({id: 35, stock})
      }
      return ok({stock, items: [], totalElements: 0, page: 0, size: 20})
    })
    await signIn('owner', {})
    const root = createRoot(mountPoint)
    context.after(async () => { await act(async () => root.unmount()) })
    const render = key => act(async () => root.render(dialogs.wrap(
      React.createElement(StockDeductionPage, {key, account, storeId: '21', mode}))))
    const button = label => [...mountPoint.querySelectorAll('button')].find(node => node.textContent === label)
    const field = name => mountPoint.querySelector(`[name="${name}"]`)
    const balance = () => [...mountPoint.querySelectorAll('.entry-balance strong')].map(node => node.textContent)
    await render('first')
    await fill(field('quantity'), String(quantity))
    assert.deepEqual(balance(), [`${initial} 개`, `${initial - quantity} 개`])
    if (mode === 'sale') await fill(field('amount'), '14000')
    else await act(async () => field('loss').click())
    await clickButton(button(mode === 'sale' ? '판매 저장' : '출고 저장'))
    if (mode === 'issue') await dialogs.accept(quantity * 2 >= initial ? '그대로 저장' : '저장')
    assert.equal(requests.length, 1)
    assert.match(requests[0].key, /^[0-9a-f-]{36}$/)
    await render('restored')
    assert.equal(field('quantity').value, String(quantity))
    assert.deepEqual(balance(), [`${initial - quantity} 개`, '확인 필요'])
    assert.doesNotMatch(mountPoint.textContent, /재고 부족|현재고보다 많은 수량/)
    assert.equal(field('itemId').disabled, true)
    assert.equal(field(mode === 'sale' ? 'amount' : 'loss').disabled, true)
    await clickButton(button('같은 요청 다시 확인'))
    assert.equal(field('quantity').disabled, true)
    assert.deepEqual(balance(), [`${initial - quantity} 개`, '확인 필요'])
    await clickButton(button('같은 요청 다시 확인'))
    assert.deepEqual(requests, Array(3).fill(requests[0]))
    assert.equal(button('같은 요청 다시 확인'), undefined)
    assert.equal(field('quantity').disabled, false)
    assert.equal(checks, mode === 'sale' && quantity >= 10 ? 1 : 0)
    if (initial === quantity) assert.match(mountPoint.textContent, /현재고가 없습니다/)
    else assert.deepEqual(balance(), [`${initial - quantity} 개`, `${initial - quantity - 1} 개`])
    await render('complete')
    assert.equal(field('quantity').value, '1')
    assert.equal(button('같은 요청 다시 확인'), undefined)
  })
}

test('마지막 판매 품목이 삭제돼도 미확정 입력과 최초 저장 성공 결과를 표시한다', async context => {
  sessionStorage.clear()
  const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
  const key = crypto.randomUUID()
  const storageKey = 'stockflow.deduction-attempt:OWNER:1:21:sale'
  const body = {itemId: '7', quantity: '7', amount: '14000'}
  const requests = []
  context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    if (url === '/api/auth/owners/login') return ok({accessToken: `test.${token}.test`, expiresIn: 900})
    if (url === '/api/auth/me') return ok(account)
    if (options.method === 'POST' && url.endsWith('/sales')) {
      requests.push({key: options.headers['Idempotency-Key'], body: JSON.parse(options.body)})
      return ok({id: 35, stock: {itemId: 7, quantity: 3, unit: 'EA', version: 2}})
    }
    return ok({items: [], totalElements: 0, page: 0, size: 20})
  })
  await signIn('owner', {})
  sessionStorage.setItem(storageKey, JSON.stringify({key, body}))
  const root = createRoot(mountPoint)
  context.after(async () => { await act(async () => root.unmount()); sessionStorage.clear() })
  await act(async () => root.render(dialogs.wrap(React.createElement(StockDeductionPage, {account, storeId: '21', mode: 'sale'}))))
  const quantity = mountPoint.querySelector('[name="quantity"]')
  assert.equal(quantity?.value, '7')
  assert.equal(quantity.disabled, true)
  assert.equal(mountPoint.querySelector('[name="amount"]').value, '14000')
  await clickButton([...mountPoint.querySelectorAll('button')].find(node => node.textContent === '같은 요청 다시 확인'))
  assert.deepEqual(requests, [{key, body: {itemId: 7, quantity: 7, amount: 14000}}])
  assert.equal(sessionStorage.getItem(storageKey), null)
  assert.match(mountPoint.textContent, /판매.*저장.*확인/)
  assert.doesNotMatch(mountPoint.textContent, /현재고를 갱신/)
})

for (const accessible of [true, false]) {
  test(`판매 재확인 404 후 ${accessible ? '품목 삭제를 확인하면 입력을 유지하고 새 키로 저장한다' : '점포 접근이 거절되면 기존 키를 보존한다'}`, async context => {
    sessionStorage.clear()
    const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
    const requests = []
    const failure = (status, code) => Response.json({status, code, message: '조회 실패', errors: []}, {status})
    context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
      if (url === '/api/auth/owners/login') return ok({accessToken: `test.${token}.test`, expiresIn: 900})
      if (url === '/api/auth/me') return ok(account)
      const path = new URL(url, window.location.origin).pathname
      if (path.endsWith('/items')) {
        if (requests.length && !accessible) return failure(403, 'ACCESS_DENIED')
        const items = (requests.length ? [8] : [7, 8]).map(id => ({
          id, name: '쿠키' + id, itemKind: 'RETAIL', baseUnit: 'EA',
        }))
        return ok({items, totalElements: items.length})
      }
      if (path.endsWith('/stock')) return ok({itemId: Number(path.split('/').at(-2)), quantity: 20, unit: 'EA', version: 1})
      if (options.method === 'POST' && path.endsWith('/sales')) {
        requests.push({key: options.headers['Idempotency-Key'], body: options.body})
        if (requests.length === 1) throw new TypeError('연결 끊김')
        if (requests.length === 2) return failure(404, 'RESOURCE_NOT_FOUND')
        return ok({id: 35, stock: {itemId: 8, quantity: 13, unit: 'EA', version: 2}})
      }
      return ok({items: [], totalElements: 0, page: 0, size: 20})
    })
    await signIn('owner', {})
    const root = createRoot(mountPoint)
    context.after(async () => { await act(async () => root.unmount()); sessionStorage.clear() })
    await act(async () => root.render(dialogs.wrap(React.createElement(StockDeductionPage, {account, storeId: '21', mode: 'sale'}))))
    const button = label => [...mountPoint.querySelectorAll('button')].find(node => node.textContent === label)
    const field = name => mountPoint.querySelector(`[name="${name}"]`)
    await fill(field('quantity'), '7')
    await fill(field('amount'), '14000')
    await clickButton(button('판매 저장'))
    await clickButton(button('같은 요청 다시 확인'))
    assert.deepEqual(requests[1], requests[0])
    const stored = sessionStorage.getItem('stockflow.deduction-attempt:OWNER:1:21:sale')
    if (!accessible) {
      assert.equal(JSON.parse(stored).key, requests[0].key)
      assert.ok(button('같은 요청 다시 확인'))
      assert.equal(button('판매 저장'), undefined)
      return
    }
    assert.equal(stored, null)
    assert.equal(field('quantity').value, '7')
    assert.equal(field('amount').value, '14000')
    assert.equal(field('itemId').disabled, false)
    assert.equal(button('판매 저장').disabled, true)
    await act(async () => {
      const select = field('itemId')
      select.value = '8'
      select.dispatchEvent(new window.Event('change', {bubbles: true}))
    })
    await clickButton(button('판매 저장'))
    assert.notEqual(requests[2].key, requests[0].key)
    assert.equal(JSON.parse(requests[2].body).itemId, 8)
  })
}

for (const action of ['correction', 'cancellation']) {
  test(`판매 ${action === 'correction' ? '정정' : '취소'} 중 만료되면 결제 안내와 추적 ID를 표시하고 입력·재저장을 막는다`, async context => {
    let currentAccount = account
    let writes = 0
    sessionStorage.clear()
    const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
    context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
      const method = options.method ?? 'GET'
      if (url === '/api/auth/owners/login') return ok({accessToken: `test.${token}.test`, expiresIn: 900})
      if (url === '/api/auth/me') return ok(currentAccount)
      const path = new URL(url, window.location.origin).pathname
      if (method === 'GET' && path === '/api/stores/21/items') return ok({items: [
        {id: 7, name: '테스트 품목', itemKind: 'RETAIL', baseUnit: 'EA', defaultSaleUnitPrice: 1500},
      ], totalElements: 1})
      if (method === 'GET' && path === '/api/stores/21/items/7/stock') return ok({itemId: 7, quantity: 20, unit: 'EA', version: 1})
      if (method === 'GET' && path === '/api/stores/21/sales') return ok({page: 0, size: 20, totalElements: 1, items: [
        {id: 41, soldAt: '2026-12-15T01:00:00Z', itemId: 7, effectiveQuantity: 2, effectiveAmount: 2000},
      ]})
      if (method === 'GET' && path === '/api/stores/21/sales/41') return ok({id: 41, soldAt: '2026-12-15T01:00:00Z',
        itemId: 7, quantity: 2, amount: 2000, effectiveQuantity: 2, effectiveAmount: 2000, cancelled: false})
      const endpoint = action === 'correction' ? '/sales/41/corrections' : '/sales/41/cancellations'
      if (method === 'POST' && path.endsWith(endpoint)) {
        writes++
        currentAccount = {...account, ownerContext: {entitlementState: 'INACTIVE'}}
        return Response.json({code: 'ENTITLEMENT_REQUIRED', message: '이용권을 확인해 주세요.',
          traceId: `qa-sale-${action}`}, {status: 403})
      }
      return Response.json({code: 'INTERNAL_ERROR', message: `unexpected ${method} ${path}`}, {status: 500})
    })

    await signIn('owner', {})
    const root = createRoot(mountPoint)
    context.after(async () => act(async () => root.unmount()))
    await act(async () => root.render(dialogs.wrap(React.createElement(StockDeductionPage, {account, storeId: '21', mode: 'sale'}))))
    await new Promise(resolve => setTimeout(resolve, 0))
    await act(async () => mountPoint.querySelector('tbody button').click())
    await new Promise(resolve => setTimeout(resolve, 0))

    const label = action === 'correction' ? '판매 정정' : '판매 취소'
    await act(async () => [...mountPoint.querySelectorAll('summary')].find(node => node.textContent.includes(label)).click())
    const form = [...mountPoint.querySelectorAll('form')].find(node => node.textContent.includes(label))
    if (action === 'correction') {
      await fill(form.querySelector('input[name="quantity"]'), '3')
      await fill(form.querySelector('input[name="amount"]'), '3000')
    }
    await fill(form.querySelector('textarea[name="reason"]'), '이용권 만료 재현')
    await act(async () => form.querySelector('button[type="submit"]').click())
    await new Promise(resolve => setTimeout(resolve, 0))

    assert.equal(writes, 1)
    assert.match(form.textContent, /이용권이 만료되어/)
    assert.equal(form.querySelector('a[href="/billing"]')?.textContent, '결제·환불로 이동')
    assert.ok(form.textContent.includes(`qa-sale-${action}`))
    assert.equal(form.querySelector('textarea[name="reason"]').disabled, true)
    assert.equal(form.querySelector('button[type="submit"]').disabled, true)
    if (action === 'correction') {
      assert.equal(form.querySelector('input[name="quantity"]').value, '3')
      assert.equal(form.querySelector('input[name="quantity"]').disabled, true)
      assert.equal(form.querySelector('input[name="amount"]').value, '3000')
      assert.equal(form.querySelector('input[name="amount"]').disabled, true)
    }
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
  await act(async () => root.render(dialogs.wrap(React.createElement(StockDeductionPage, {account, storeId: '21', mode: 'sale'}))))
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
  await act(async () => root.render(dialogs.wrap(React.createElement(StockDeductionPage, {account, storeId: '21', mode: 'sale'}))))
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
  await act(async () => root.render(dialogs.wrap(React.createElement(StockDeductionPage, {account, storeId: '21', mode: 'sale'}))))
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

test('출고는 선택한 품목의 소비·폐기만 표시하고 재고 부족을 해소한 뒤 한 번만 저장한다', async context => {
  sessionStorage.clear()
  const token = Buffer.from(JSON.stringify({sid: crypto.randomUUID()})).toString('base64url')
  const items = [{id: 7, name: '원두', itemKind: 'INGREDIENT', baseUnit: 'G'},
    {id: 8, name: '우유', itemKind: 'INGREDIENT', baseUnit: 'ML'}]
  const delayed = Promise.withResolvers()
  const bodies = []
  const unexpected = []
  const stock = {itemId: 8, quantity: '9007199254740993', unit: 'ML', version: 4}
  const movement = (type, id) => ({id, version: id, type, occurredAt: '2026-12-17T01:00:00Z', quantityDelta: -id})
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    const path = new URL(url, window.location.origin).pathname
    if (path === '/api/auth/owners/login') return ok({accessToken: `test.${token}.test`, expiresIn: 900})
    if (path === '/api/auth/me') return ok(account)
    if (path.endsWith('/items')) return ok({items, totalElements: 2})
    if (path.endsWith('/7/stock')) return ok({itemId: 7, quantity: 2, unit: 'G', version: 2})
    if (path.endsWith('/7/stock/movements')) return delayed.promise
    if (path.endsWith('/8/stock')) return ok(stock)
    if (path.endsWith('/8/stock/movements')) return ok({stock, items: [
      movement('CONSUMPTION_ISSUE', 1), movement('SALE', 2), movement('CORRECTION', 3), movement('OTHER_ISSUE', 4),
    ]})
    if (options.method === 'POST' && path.endsWith('/issues')) {
      bodies.push(options.body)
      return ok({id: 33, stock: {...stock, quantity: 1, version: 5}})
    }
    unexpected.push(url)
    return new Response(null, {status: 500})
  })
  await signIn('owner', {})
  const root = createRoot(mountPoint)
  context.after(async () => {
    await act(async () => root.unmount())
    assert.deepEqual(unexpected, [])
  })
  await act(async () => root.render(dialogs.wrap(React.createElement(StockDeductionPage, {account, storeId: '21', mode: 'issue'}))))
  const quantity = mountPoint.querySelector('[name="quantity"]')
  const submit = quantity.form.querySelector('[type="submit"]')
  await fill(quantity, '3')
  assert.ok(submit.disabled)
  assert.match(mountPoint.textContent, /재고 부족/)
  const item = quantity.form.elements.itemId
  await act(async () => {
    item.value = '8'
    item.dispatchEvent(new window.Event('change', {bubbles: true}))
  })
  await act(async () => delayed.resolve(ok({items: [movement('OTHER_ISSUE', 99)]})))
  const rows = [...mountPoint.querySelectorAll('.entry-table tbody tr')]
  assert.equal(rows.length, 2)
  assert.match(rows[0].textContent, /우유.*4mL폐기·분실/)
  assert.match(rows[1].textContent, /우유.*1mL소비/)
  await fill(quantity, '9007199254740992')
  assert.match(mountPoint.querySelector('.entry-balance').textContent, /출고 후1 mL/)
  await clickButton(quantity.form.elements.loss)
  await clickButton(submit)
  assert.equal(bodies.length, 0)
  assert.match(mountPoint.querySelector('dialog[open]').textContent, /상당량/)
  await dialogs.accept('그대로 저장')
  assert.equal(bodies.length, 1)
  assert.match(bodies[0], /"quantity":9007199254740992/)
  assert.equal(JSON.parse(bodies[0]).loss, true)
  assert.equal(quantity.form.elements.loss.checked, false)
  assert.match(mountPoint.querySelector('.entry-balance').textContent, /현재고 1 mL/)
})
