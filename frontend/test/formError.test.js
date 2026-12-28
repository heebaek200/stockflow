import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'
import { ApiError } from '../src/api/ApiError.js'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores' })
const { window } = dom
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage', 'FormData']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? window : window[name] })
}
Object.defineProperty(globalThis, 'navigator', { configurable: true, value: {
  userAgent: window.navigator.userAgent, locks: { request: (_name, callback) => callback() },
} })
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
const { FormError } = await vite.ssrLoadModule('/src/components/forms/FormError.jsx')
const { StoreCreatePage } = await vite.ssrLoadModule('/src/pages/stores/StoreCreatePage.jsx')
const { StoresPage } = await vite.ssrLoadModule('/src/pages/stores/StoresPage.jsx')
const { StoreSettingsPage } = await vite.ssrLoadModule('/src/pages/stores/StoreSettingsPage.jsx')
const { App } = await vite.ssrLoadModule('/src/app/App.jsx')
const { getSelectedStoreId, markStoreSelected } = await vite.ssrLoadModule('/src/pages/stores/storeSelectionState.js')
const { DialogProvider } = await vite.ssrLoadModule('/src/components/ui/Dialogs.jsx')
const { signIn, signOut } = await vite.ssrLoadModule('/src/auth/session.js')

const traceId = '00-0123456789abcdef0123456789abcdef-0123456789abcdef-01'
const account = { accountId: 19, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
const target = document.querySelector('#root')

function assertSupportDetails(container, message, expectedId = traceId) {
  const alert = [...container.querySelectorAll('[role="alert"]')].find(element => element.textContent === message)
  assert.ok(alert, message)
  assert.ok(!alert.textContent.includes(expectedId))
  const details = alert.parentElement.querySelector('details')
  assert.equal(details.open, false)
  assert.equal(details.querySelector('summary').textContent, '문의용 상세')
  details.querySelector('summary').click()
  assert.equal(details.open, true)
  assert.equal(details.querySelector('code').textContent, expectedId)
}

test('preserves the full server trace ID in collapsed support details', () => {
  const error = new ApiError(500, { message: '요청을 처리하지 못했습니다.', traceId })
  const template = document.createElement('template')
  template.innerHTML = renderToStaticMarkup(React.createElement(FormError, { error }))
  const container = document.createElement('div')
  container.append(template.content)
  assert.equal(error.traceId, traceId)
  assertSupportDetails(container, error.message)
})

test('does not display a trace ID when the server did not provide one', () => {
  const error = new ApiError(500, { message: '요청을 처리하지 못했습니다.' })
  const html = renderToStaticMarkup(React.createElement(FormError, { error }))

  assert.equal(error.traceId, undefined)
  assert.doesNotMatch(html, /<details|문의용 상세/)
})

test('displays the retry wait time returned by the server', () => {
  const error = new ApiError(429, { message: '잠시 뒤 다시 시도해 주세요.' }, 17)
  const html = renderToStaticMarkup(React.createElement(FormError, { error }))

  assert.match(html, /잠시 뒤 다시 시도해 주세요\. \(17초\)/)
})

function fakeStoreApi(t, handleRequest, { items = [] } = {}) {
  return t.mock.method(globalThis, 'fetch', async (url, options) => {
    const ok = data => Response.json({ code: 'SUCCESS', data })
    if (url.endsWith('/login')) {
      const payload = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
      return ok({ accessToken: 'test.' + payload + '.test', expiresIn: 900 })
    }
    if (url === '/api/auth/me') return ok(account)
    if (url.includes('/items?')) return ok({ items, totalElements: items.length })
    if (url.endsWith('/stock-alerts')) return ok({ headerEnabled: false, emailEnabled: false, dailySendAt: '09:00' })
    return handleRequest(url, options)
  })
}

async function mount(t, page, props) {
  const root = createRoot(target)
  t.after(async () => { await act(async () => root.unmount()) })
  await act(async () => root.render(React.createElement(DialogProvider, null, React.createElement(page, props))))
  return root
}

for (const [page, method, endpoint] of [
  [StoreCreatePage, 'POST', '/api/stores'],
  [StoreSettingsPage, 'PUT', '/api/stores/21'],
]) {
  test(`${page.name} 행정동 검색 Enter는 저장을 막고 한글 조합과 지역 선택을 유지한다`, async t => {
    const writes = []
    fakeStoreApi(t, (url, options) => {
      writes.push([url, options.method, JSON.parse(options.body).areaCode])
      return Response.json({ code: 'VALIDATION_FAILED', message: '입력 확인' }, { status: 400 })
    })
    await signIn('owner', {})
    await mount(t, page, { account, storeId: '21', store: { id: 21, name: '테스트점' } })
    await changeField('[name=name]', '전포점')
    await changeField('[type=search]', '전포1동')
    const search = target.querySelector('[type=search]')
    function press(key, isComposing = false) {
      const event = new window.KeyboardEvent('keydown', { key, isComposing, bubbles: true, cancelable: true })
      search.dispatchEvent(event)
      return event.defaultPrevented
    }
    assert.equal(press('Enter', true), false)
    assert.equal(press('ArrowDown'), false)
    assert.equal(press('Enter'), true)
    assert.equal(target.querySelector('[name=areaCode]').value, '')
    await changeField('[name=areaCode]', 'SIM_BUSAN_JEONPO1')
    assert.equal(press('Enter'), true)
    assert.deepEqual(writes, [])
    await act(async () => search.form.requestSubmit())
    assert.deepEqual(writes, [[endpoint, method, 'SIM_BUSAN_JEONPO1']])
  })

  test(`${page.name} 단계별 지역 선택과 전국 검색은 같은 코드를 저장하고 탐색 중 기존 선택을 보존한다`, async t => {
    const writes = []
    fakeStoreApi(t, (url, options) => {
      if (url !== endpoint || options.method !== method) return Response.json({ data: { seasons: [] } })
      writes.push(JSON.parse(options.body))
      return Response.json({ code: 'VALIDATION_FAILED', message: '입력 확인' }, { status: 400 })
    })
    await signIn('owner', {})
    await mount(t, page, { account, storeId: '21', store: { id: 21, name: '점포', areaCode: '4111156000' } })
    const field = name => target.querySelector(`[name="${name}"]`)
    const change = (name, value) => changeField(`[name="${name}"]`, value)
    const submit = () => act(async () => field('name').form.requestSubmit())
    await change('name', '지역 테스트')
    if (page === StoreSettingsPage) {
      assert.equal(field('province').value, '경기도')
      assert.equal(field('district').value, '수원시 장안구')
      assert.equal(field('areaCode').value, '4111156000')
    } else {
      assert.equal(field('district').disabled, true)
      assert.equal(field('areaCode').disabled, true)
    }
    await change('province', '부산광역시')
    assert.equal(field('district').value, '')
    assert.equal(field('areaCode').disabled, true)
    await change('district', '부산진구')
    await change('areaCode', 'SIM_BUSAN_JEONPO1')
    await change('province', '경기도')
    await change('district', '수원시 장안구')
    assert.equal(field('areaCode').value, '')
    assert.match(target.textContent, /부산광역시 부산진구 전포1동/)
    await submit()
    await change('areaCode', '4111156000')
    await submit()
    await change('province', '세종특별자치시')
    assert.equal(field('district').disabled, true)
    await change('areaCode', '3611025000')
    await changeField('[type=search]', '없는지역')
    assert.match(target.textContent, /검색 결과가 없습니다/)
    await submit()
    await changeField('[type=search]', '전포제1동')
    await change('areaCode', 'SIM_BUSAN_JEONPO1')
    assert.equal(field('province').value, '부산광역시')
    assert.equal(field('district').value, '부산진구')
    await submit()
    await act(async () => [...target.querySelectorAll('button')].find(b => b.textContent === '지역 해제').click())
    await submit()
    assert.deepEqual(writes.map(body => body.areaCode), ['SIM_BUSAN_JEONPO1', '4111156000', '3611025000', 'SIM_BUSAN_JEONPO1', null])
    assert.ok(writes.every(body => !('province' in body) && !('district' in body)))
  })

  test(`${page.name} shows field validation, API support details, and a network error without details`, async t => {
    const message = '점포 이름이 너무 깁니다. 이름을 줄인 뒤 다시 제출해 주세요.'
    const fieldMessage = '점포 이름을 100자 이내로 줄여 주세요.'
    const writes = []
    fakeStoreApi(t, (url, options) => {
      assert.equal(url, endpoint)
      assert.equal(options.method, method)
      writes.push(JSON.parse(options.body))
      if (writes.length === 3) throw new TypeError('offline')
      return Response.json({
        status: 400,
        code: 'VALIDATION_FAILED',
        message: '입력값을 확인해 주세요.',
        data: null,
        errors: [{ field: 'name', code: 'OUT_OF_RANGE', message: '입력값을 확인해 주세요.' }],
        traceId: writes.length === 1 ? traceId : null,
      }, { status: 400 })
    })
    await signIn('owner', {})
    await mount(t, page, { account, storeId: '21', store: { id: 21, name: '테스트점' } })
    const input = target.querySelector('[name="name"]')
    const form = input.form
    async function submitName(name) {
      await act(async () => {
        Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(input, name)
        input.dispatchEvent(new window.Event('input', { bubbles: true }))
      })
      await act(async () => form.requestSubmit())
    }

    for (const invalidName of ['', '   ', '\u00A0', '\u2007', '\u202F', '\uFEFF', ' \u3000\u00A0 \u202F\u2007 ']) {
      await submitName(invalidName)
      assert.equal(writes.length, 0)
      assert.equal(document.getElementById(input.getAttribute('aria-describedby'))?.textContent,
        '공백을 제외한 점포 이름을 입력해 주세요.')
      assert.equal(form.querySelector('details'), null)
    }

    const tooLong = '가'.repeat(101)
    await submitName(`  ${tooLong}  `)
    assert.equal(writes[0].name, tooLong)
    assert.equal(document.getElementById(input.getAttribute('aria-describedby')).textContent, fieldMessage)
    assertSupportDetails(form, message)

    await submitName('나'.repeat(101))
    assert.equal(form.querySelector('[role="alert"]').textContent, message)
    assert.equal(form.querySelector('details'), null)

    await submitName('다시 시도할 점포')
    assert.equal(writes.length, 3)
    assert.match(form.querySelector('[role="alert"]').textContent, /서버에 연결할 수 없습니다.*다시 시도/)
    assert.equal(form.querySelector('details'), null)
  })
}

async function changeField(name, value) {
  const input = target.querySelector(name)
  const select = input.tagName === 'SELECT'
  await act(async () => {
    Object.getOwnPropertyDescriptor(Object.getPrototypeOf(input), 'value').set.call(input, value)
    input.dispatchEvent(new window.Event(select ? 'change' : 'input', { bubbles: true }))
  })
}

test('지역 검색은 코드만 저장하고 응답 누락 후 재진입은 재전송 없이 입력과 안내를 복원한다', async t => {
  const writes = []
  fakeStoreApi(t, (url, options) => {
    if (url.endsWith('/logout')) return new Response(null, { status: 204 })
    writes.push(JSON.parse(options.body))
    throw new TypeError('offline')
  })
  await signIn('owner', {})
  const root = await mount(t, StoreCreatePage, { account })
  await changeField('[name=name]', '  전포점  ')
  await changeField('[type=search]', '전포제1동')
  await changeField('[name=areaCode]', 'SIM_BUSAN_JEONPO1')
  await changeField('[type=search]', '서울특별시 종로구 사직동')
  assert.match(target.textContent, /서울특별시 종로구 사직동/)
  await changeField('[name=salesBand]', 'TIER_HIGH')
  await changeField('[name=sizeBand]', 'SMALL_TAKEOUT')
  await act(async () => target.querySelector('form').requestSubmit())
  await act(async () => root.render(null))
  await act(async () => root.render(React.createElement(StoreCreatePage, { account })))
  assert.equal(target.querySelector('[name=name]').value, '  전포점  ')
  assert.equal(target.querySelector('[name=province]').value, '부산광역시')
  assert.equal(target.querySelector('[name=district]').value, '부산진구')
  assert.equal(target.querySelector('[name=areaCode]').value, 'SIM_BUSAN_JEONPO1')
  assert.match(target.textContent, /점포 목록/)
  assert.deepEqual(writes, [{ name: '전포점', areaCode: 'SIM_BUSAN_JEONPO1', salesBand: 'TIER_HIGH', sizeBand: 'SMALL_TAKEOUT' }])
  await act(async () => root.render(React.createElement(StoreCreatePage, { account: { ...account, accountId: 20 } })))
  assert.equal(target.querySelector('[name=name]').value, '')
  await signOut()
  assert.equal(sessionStorage.getItem('stockflow.store-registration'), null)
})

/** 모의 등록 응답을 처리한 뒤 추가 요청과 재진입 시의 화면을 검증할 수 있게 한다. */
async function submitRegistration(t, response) {
  const calls = []
  fakeStoreApi(t, (url, options) => {
    calls.push([options.method, url])
    if (url.startsWith('/api/stores?')) return Response.json({ data: { totalElements: 1 } })
    return response
  })
  await signIn('owner', {})
  markStoreSelected(account.accountId, '31')
  t.after(() => markStoreSelected(account.accountId, null))
  const root = await mount(t, StoreCreatePage, { account })
  await changeField('[name=name]', '전포점')
  await changeField('[name=salesBand]', 'TIER_MID')
  await act(async () => target.querySelector('form').requestSubmit())
  return { calls, root }
}

/** 큰 정수가 테스트 데이터 생성 중 반올림되지 않도록 JSON 토큰을 직접 넣는다. */
function createdStoreResponse(idToken) {
  return new Response(`{"data":{"id":${idToken}}}`, { status: 201, headers: { 'Content-Type': 'application/json' } })
}

for (const [description, response] of [
  ['HTML 408', new Response('<html>Timeout</html>', { status: 408, headers: { 'Content-Type': 'text/html' } })],
  ['JSON 408', Response.json({ code: 'REQUEST_TIMEOUT', message: '시간 초과' }, { status: 408 })],
  ['HTML 400', new Response('Bad Request', { status: 400, headers: { 'Content-Type': 'text/html' } })],
  ['오류 코드가 다른 400', Response.json({ code: 'UNKNOWN', message: '잘못된 응답' }, { status: 400 })],
  ['ID가 없는 201', Response.json({ data: {} }, { status: 201 })],
  ...['null', '0', '-1', '1.5', '"21"', '[1]', '9223372036854775808'].map(id =>
    [`ID가 ${id}인 201`, createdStoreResponse(id)]),
]) {
  test(`점포 등록 결과 미확정(${description}) 시 재진입까지 입력과 목록 확인 안내를 유지한다`, async t => {
    const { calls, root } = await submitRegistration(t, response)
    function assertUncertain() {
      assert.equal(target.querySelector('[name=name]').value, '전포점')
      assert.equal(target.querySelector('[name=salesBand]').value, 'TIER_MID')
      assert.match(target.textContent, /등록 결과를 확인하지 못했습니다/)
      assert.equal(target.querySelector('a[href="/stores"]')?.textContent, '점포 목록')
      assert.doesNotMatch(target.textContent, /점포를 등록했습니다/)
      assert.equal(getSelectedStoreId(account.accountId), '31')
      assert.deepEqual(calls, [['POST', '/api/stores']])
    }
    assertUncertain()
    await act(async () => root.render(null))
    await act(async () => root.render(React.createElement(StoreCreatePage, { account })))
    assertUncertain()
  })
}

for (const [status, code] of [[400, 'VALIDATION_FAILED'], [403, 'ENTITLEMENT_REQUIRED']]) {
  test(`점포 등록 거절(${code}) 시 미확정 안내 없이 입력만 복원한다`, async t => {
    const { root } = await submitRegistration(t, Response.json({ code, message: '등록 거절' }, { status }))
    assert.match(target.textContent, /등록 거절/)
    assert.equal(target.querySelector('a[href="/stores"]'), null)
    await act(async () => root.render(null))
    await act(async () => root.render(React.createElement(StoreCreatePage, { account })))
    assert.equal(target.querySelector('[name=name]').value, '전포점')
    assert.equal(target.querySelector('a[href="/stores"]'), null)
  })
}

for (const id of ['21', '9223372036854775807']) {
  test(`점포 등록 성공 시 입력을 지우고 첫 점포를 정확히 선택한다 (ID ${id})`, async t => {
    const { calls } = await submitRegistration(t, createdStoreResponse(id))
    assert.match(target.textContent, /점포를 등록했습니다/)
    assert.equal(sessionStorage.getItem('stockflow.store-registration'), null)
    assert.equal(getSelectedStoreId(account.accountId), id)
    assert.deepEqual(calls, [['POST', '/api/stores'], ['GET', '/api/stores?page=0&size=100']])
  })
}

test('기존 코드 보존과 개별 선택 해제', async t => {
  const writes = []
  const store = { id: 21, name: '점포', areaCode: 'legacy', salesBand: 'LOW', sizeBand: 'SMALL' }
  fakeStoreApi(t, (url, options) => {
    writes.push(JSON.parse(options.body))
    return Response.json({ data: store })
  })
  await signIn('owner', {})
  await mount(t, StoreSettingsPage, { account, storeId: '21', store, onStoreUpdated() {} })
  await changeField('[name=name]', '수정')
  await act(async () => target.querySelector('[name=name]').form.requestSubmit())
  await changeField('[name=sizeBand]', '')
  await act(async () => target.querySelector('[name=name]').form.requestSubmit())
  assert.deepEqual(writes[0], { name: '수정', areaCode: 'legacy', salesBand: 'LOW', sizeBand: 'SMALL' })
  assert.deepEqual(writes[1], { ...writes[0], sizeBand: null })
})

test('점포 카드 더보기에서 선택을 바꾸지 않고 삭제하며 마지막 삭제 후 빈 목록을 표시한다', async t => {
  const originalController = globalThis.AbortController
  globalThis.AbortController = window.AbortController
  t.after(() => { globalThis.AbortController = originalController })
  const deletes = []
  fakeStoreApi(t, (url, options) => {
    if (url.startsWith('/api/stores?')) return new Response(
      '{"data":{"items":[{"id":21,"name":"전포점","deletable":true},{"id":9007199254740993,"name":"광안리점","deletable":true}],"totalElements":2}}',
      { headers: { 'Content-Type': 'application/json' } })
    deletes.push([options.method, url])
    return new Response(null, { status: 204 })
  })
  window.HTMLDialogElement.prototype.showModal = function () { this.open = true }
  window.HTMLDialogElement.prototype.close = function () { this.open = false }
  await signIn('owner', {})
  markStoreSelected(account.accountId, '21')
  await mount(t, StoresPage, { account: { ...account, ownerContext: { entitlementState: 'INACTIVE' } } })
  const button = label => target.querySelector(`[aria-label="${label}"]`)
  const click = text => act(async () => [...target.querySelectorAll('button')].find(b => b.textContent === text).click())
  const more = name => act(async () => button(name + ' 더보기').click())
  async function remove(name, answer) {
    await more(name)
    await click('점포 삭제')
    assert.ok(target.querySelector('dialog').textContent.includes(name))
    assert.match(target.querySelector('dialog').textContent, /복구할 수 없습니다/)
    await click(answer)
  }
  assert.doesNotMatch(target.textContent, /삭제 가능|삭제 제한|점포 삭제/)
  await act(async () => button('전포점 선택').click())
  await more('광안리점')
  await act(async () => button('광안리점 더보기').dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true })))
  assert.equal(button('광안리점 더보기').getAttribute('aria-expanded'), 'false')
  await remove('광안리점', '취소')
  assert.deepEqual(deletes, [])
  assert.equal(getSelectedStoreId(account.accountId), '21')
  await remove('광안리점', '확인')
  assert.equal(button('광안리점 선택'), null)
  assert.equal(button('전포점 선택').getAttribute('aria-pressed'), 'true')
  assert.equal(getSelectedStoreId(account.accountId), '21')
  assert.match(target.textContent, /총 1곳/)
  await remove('전포점', '확인')
  assert.deepEqual(deletes, [['DELETE', '/api/stores/9007199254740993'], ['DELETE', '/api/stores/21']])
  assert.equal(getSelectedStoreId(account.accountId), null)
  assert.match(target.textContent, /등록된 점포가 없습니다/)
  assert.equal(target.querySelector('.store-selection-scene'), null)
})

test('포커스 정보창이 점포별 첫 설정과 재고 부족을 표시하고 이전 요청을 무효화한다', async t => {
  const { StoreFocusPanel } = await vite.ssrLoadModule('/src/pages/stores/StoreFocusPanel.jsx')
  const { onboardingSteps } = await vite.ssrLoadModule('/src/pages/stores/onboardingSteps.js')
  const lateStock = Promise.withResolvers()
  const completedSteps = onboardingSteps.map(({ code }) => ({ stepCode: code, completedAt: '2026-12-28T00:00:00Z' }))
  const paths = []
  const items = [{ id: 1, shortageThreshold: 10 }, { id: 2, shortageThreshold: 10 }]
  fakeStoreApi(t, async url => {
    paths.push(url)
    const storeId = Number(url.split('/')[3])
    if (url.endsWith('/onboarding')) {
      if (storeId === 23) return Response.json({ code: 'INTERNAL_SERVER_ERROR' }, { status: 500 })
      const steps = storeId === 22 ? completedSteps.slice(0, 3) : completedSteps
      return Response.json({ data: { storeId, steps } })
    }
    const itemId = Number(url.split('/')[5])
    if (storeId === 24) await lateStock.promise
    if (storeId === 26) return Response.json({ code: 'INTERNAL_SERVER_ERROR' }, { status: 500 })
    const quantity = storeId === 25 || itemId === 2 ? 10 : 9
    return Response.json({ data: { itemId, quantity, version: 1 } })
  }, { items })
  await signIn('owner', {})
  const opened = []
  const panel = (store, onboardingComplete) => React.createElement(StoreFocusPanel, {
    key: store.id, store, onboardingComplete, onOpen: () => opened.push(store.id),
  })
  const first = { id: 21, name: '전포점', areaCode: 'SIM_BUSAN_JEONPO1' }
  const root = await mount(t, StoreFocusPanel, { key: first.id, store: first, onOpen: () => opened.push(first.id) })
  assert.match(target.textContent, /전포점부산광역시 부산진구 전포1동재고 부족 1품목/)

  const focus = (store, onboardingComplete) => act(async () => root.render(
    React.createElement(DialogProvider, null, panel(store, onboardingComplete))))
  await focus({ id: 24, name: '느린 점포' })
  assert.match(target.textContent, /재고 확인 중/)
  await focus({ id: 22, name: '연남점' })
  assert.match(target.textContent, /연남점첫 설정 2단계 남음/)
  await act(async () => lateStock.resolve())
  assert.doesNotMatch(target.textContent, /느린 점포|재고 부족/)
  assert.deepEqual(paths.filter(path => path.startsWith('/api/stores/22/')), ['/api/stores/22/onboarding'])
  await act(async () => target.querySelector('button').click())
  assert.deepEqual(opened, [22])

  paths.length = 0
  await focus({ id: 22, name: '연남점' }, true)
  assert.match(target.textContent, /연남점재고 부족 1품목/)
  assert.doesNotMatch(target.textContent, /단계 남음/)
  assert.ok(paths.length > 0 && paths.every(path => path.startsWith('/api/stores/22/items/')))

  await focus({ id: 25, name: '재고 정상' }, true)
  assert.equal(target.querySelector('.store-focus-panel [role="status"]'), null)
  assert.match(target.textContent, /재고 정상점포 열기/)
  await focus({ id: 26, name: '재고 조회 실패' })
  assert.match(target.textContent, /재고 상태를 확인할 수 없습니다/)
  await focus({ id: 23, name: '첫 설정 조회 실패', areaCode: 'UNKNOWN' })
  assert.match(target.textContent, /첫 설정 상태를 확인할 수 없습니다/)
  assert.equal(target.querySelector('.store-focus-area'), null)
})

test('목록의 큰 점포 ID를 첫 설정 조회와 이동 경로까지 그대로 유지한다', async t => {
  const { listStores, getStoreOnboarding } = await vite.ssrLoadModule('/src/api/storeApi.js')
  const { resolveStoreSelectionPath } = await vite.ssrLoadModule('/src/pages/stores/storeSelectionNavigation.js')
  fakeStoreApi(t, url => {
    const headers = { 'Content-Type': 'application/json' }
    if (url.startsWith('/api/stores?')) {
      return new Response('{"data":{"items":[{"id":9007199254740993}]}}', { headers })
    }
    assert.equal(url, '/api/stores/9007199254740993/onboarding')
    return new Response('{"data":{"storeId":9007199254740993,"steps":[]}}', { headers })
  })
  await signIn('owner', {})
  const { items } = await listStores()
  assert.equal(await resolveStoreSelectionPath(items[0].id, getStoreOnboarding), '/stores/9007199254740993/onboarding')
})

test('다른 탭에서 이미 삭제한 점포는 404 응답 후 목록을 다시 조회하고 선택을 해제한다', async t => {
  const originalController = globalThis.AbortController
  globalThis.AbortController = window.AbortController
  t.after(() => { globalThis.AbortController = originalController })
  window.HTMLDialogElement.prototype.showModal = function () { this.open = true }
  window.HTMLDialogElement.prototype.close = function () { this.open = false }
  let loads = 0
  fakeStoreApi(t, (url, options) => {
    if (url.startsWith('/api/stores?')) {
      const items = [{ id: 22, name: '광안리점' }]
      if (++loads === 1) items.push({ id: 21, name: '전포점', deletable: true })
      return Response.json({ data: { items, totalElements: items.length } })
    }
    assert.equal(options.method, 'DELETE')
    assert.equal(url, '/api/stores/21')
    return Response.json({ code: 'NOT_FOUND', message: '점포를 찾을 수 없습니다.' }, { status: 404 })
  })
  await signIn('owner', {})
  markStoreSelected(account.accountId, '21')
  await mount(t, StoresPage, { account })
  await act(async () => target.querySelector('[aria-label="전포점 선택"]').click())
  await act(async () => target.querySelector('[aria-label="전포점 더보기"]').click())
  for (const label of ['점포 삭제', '확인']) {
    await act(async () => [...target.querySelectorAll('button')].find(b => b.textContent === label).click())
  }
  assert.equal(loads, 2)
  assert.equal(getSelectedStoreId(account.accountId), null)
  assert.equal(target.querySelector('[aria-label="전포점 열기"]'), null)
  assert.ok(target.querySelector('[aria-label="광안리점 열기"]'))
  assert.match(target.textContent, /총 1곳/)
  assert.match(target.textContent, /열 점포를 선택해 주세요/)
  assert.match(target.textContent, /점포를 찾을 수 없습니다/)
})

test('삭제할 수 없는 점포는 더보기를 숨기고 조회 후 삭제가 거절된 카드도 사유만 표시한다', async t => {
  const originalController = globalThis.AbortController
  globalThis.AbortController = window.AbortController
  t.after(() => { globalThis.AbortController = originalController })
  window.HTMLDialogElement.prototype.showModal = function () { this.open = true }
  window.HTMLDialogElement.prototype.close = function () { this.open = false }
  fakeStoreApi(t, url => {
    if (url.startsWith('/api/stores?')) return Response.json({ data: { items: [
      { id: 21, name: '전포점', deletable: false }, { id: 22, name: '광안리점', deletable: true },
    ] } })
    return Response.json({ code: 'CONFLICT', message: '품목 기록이 있습니다.' }, { status: 409 })
  })
  await signIn('owner', {})
  await mount(t, StoresPage, { account })
  assert.ok(target.querySelector('[aria-label="전포점 열기"]'))
  assert.equal(target.querySelector('[aria-label="전포점 더보기"]'), null)
  await act(async () => target.querySelector('[aria-label="광안리점 더보기"]').click())
  for (const label of ['점포 삭제', '확인']) {
    await act(async () => [...target.querySelectorAll('button')].find(b => b.textContent === label).click())
  }
  assert.equal(target.querySelector('[aria-expanded="true"]'), null)
  assert.equal(target.querySelector('[aria-label="광안리점 더보기"]'), null)
  assert.match(target.textContent, /품목 기록이 있습니다/)
})

test('알림 저장으로 삭제 조건이 바뀌면 설정의 삭제 영역을 갱신하고 편집 중인 점포명은 보존한다', async t => {
  let deletable = false
  fakeStoreApi(t, url => {
    if (url === '/api/stores/21') return Response.json({ data: { deletable } })
    return Response.json({ data: { seasons: [] } })
  })
  await signIn('owner', {})
  await mount(t, StoreSettingsPage, { account, storeId: '21', store: { id: 21, name: '전포점', deletable: false } })
  await changeField('[name=name]', '편집 중')
  assert.doesNotMatch(target.textContent, /점포 삭제/)
  for (deletable of [true, false]) {
    await act(async () => target.querySelector('[name=dailySendAt]').form.requestSubmit())
    assert.equal(target.textContent.includes('점포 삭제'), deletable)
    assert.equal(target.querySelector('[name=name]').value, '편집 중')
  }
})

test('늦게 도착한 기본 정보 저장 응답이 알림 저장 후의 삭제 판정을 덮어쓰지 않는다', async t => {
  const delayed = Promise.withResolvers()
  const store = { id: 21, name: '전포점', deletable: true }
  fakeStoreApi(t, (url, options) => {
    if (url !== '/api/stores/21') return Response.json({ data: { seasons: [] } })
    if (options.method === 'PUT') return delayed.promise
    return Response.json({ data: { ...store, deletable: false } })
  })
  await signIn('owner', {})
  const updated = t.mock.fn()
  await mount(t, StoreSettingsPage, { account, storeId: '21', store, onStoreUpdated: updated })
  await changeField('[name=name]', '새 이름')
  await act(async () => target.querySelector('[name=name]').form.requestSubmit())
  assert.match(target.textContent, /점포 삭제/)
  await act(async () => target.querySelector('[name=dailySendAt]').form.requestSubmit())
  assert.doesNotMatch(target.textContent, /점포 삭제/)
  await act(async () => delayed.resolve(Response.json({ data: { ...store, name: '새 이름' } })))
  assert.equal(updated.mock.calls[0].arguments[0].name, '새 이름')
  assert.doesNotMatch(target.textContent, /점포 삭제/)
})

test('설정에서 삭제에 성공하면 해당 점포의 선택을 해제한다', async t => {
  window.HTMLDialogElement.prototype.showModal = function () { this.open = true }
  window.HTMLDialogElement.prototype.close = function () { this.open = false }
  fakeStoreApi(t, (url, options) => {
    assert.equal(options.method, 'DELETE')
    assert.equal(url, '/api/stores/21')
    return new Response(null, { status: 204 })
  })
  await signIn('owner', {})
  markStoreSelected(account.accountId, '21')
  await mount(t, StoreSettingsPage, { account, storeId: '21', store: { id: 21, name: '전포점', deletable: true } })
  for (const label of ['점포 삭제', '확인']) {
    await act(async () => [...target.querySelectorAll('button')].find(b => b.textContent === label).click())
  }
  assert.equal(getSelectedStoreId(account.accountId), null)
})

test('만료 점주도 삭제할 수 있고 취소 시 미전송, 거절 시 버튼을 숨기고 이유 표시', async t => {
  let deletes = 0
  fakeStoreApi(t, (url, options) => {
    assert.equal(options.method, 'DELETE')
    assert.equal(url, '/api/stores/21')
    deletes++
    return Response.json({ code: 'CONFLICT', message: '품목 기록이 있습니다.' }, { status: 409 })
  })
  window.HTMLDialogElement.prototype.showModal = function () { this.open = true }
  window.HTMLDialogElement.prototype.close = function () { this.open = false }
  await signIn('owner', {})
  markStoreSelected(account.accountId, '21')
  await mount(t, StoreSettingsPage, { account: { ...account, ownerContext: { entitlementState: 'INACTIVE' } },
    storeId: '21', store: { id: 21, name: '전포점', deletable: true } })
  const click = text => act(async () => [...target.querySelectorAll('button')].find(b => b.textContent === text).click())
  await click('점포 삭제')
  assert.match(target.querySelector('dialog').textContent, /전포점.*복구/)
  await click('취소')
  assert.equal(deletes, 0)
  await click('점포 삭제')
  await click('확인')
  assert.equal(deletes, 1)
  assert.match(target.textContent, /품목 기록이 있습니다/)
  assert.equal(getSelectedStoreId(account.accountId), '21')
  assert.doesNotMatch(target.textContent, /점포 삭제/)
})

test('the selected store dashboard shows page-level guidance and the server trace ID when access fails', async t => {
  const dashboard = '/stores/21/dashboard'
  fakeStoreApi(t, (url, options) => {
    if (url.startsWith('/api/notifications')) return Response.json({ code: 'SUCCESS', data: { items: [], unreadCount: 0 } })
    assert.equal(url, '/api/stores/21')
    assert.equal(options.method, 'GET')
    return Response.json({ code: 'ACCESS_DENIED', message: '접근할 수 없습니다.', traceId }, { status: 403 })
  })
  await signIn('owner', {})
  markStoreSelected(account.accountId, 21)
  window.history.replaceState(null, '', dashboard)
  await mount(t, App)
  assert.equal(window.location.pathname, dashboard)
  assert.equal(target.querySelector('main h1').textContent, '권한 없음')
  assertSupportDetails(target, '이 점포 또는 기능에 접근할 권한이 없습니다. 점포 배정과 계정 권한을 확인해 주세요.')
})

test.after(async () => { await vite.close(); window.close() })
