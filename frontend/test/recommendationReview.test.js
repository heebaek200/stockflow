import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores/21/settings' })
const { window } = dom
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? window : window[name] })
}
Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { userAgent: window.navigator.userAgent, locks: { request: (_key, callback) => callback() } } })
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom' })
const [{ StoreSettingsPage }, { UsageClosurePanel }, { signIn }] = await Promise.all([
  vite.ssrLoadModule('/src/pages/stores/StoreSettingsPage.jsx'),
  vite.ssrLoadModule('/src/pages/stores/UsageClosurePanel.jsx'),
  vite.ssrLoadModule('/src/auth/session.js'),
])
test.after(async () => { await vite.close(); window.close() })
const target = document.getElementById('root')
const initial = { lookbackDays: 28, coverageDays: 7, leadTimeDays: null, shelfLifeDays: null, forecastBasis: 'DAILY_AVERAGE', safetyStockBasis: 'DAILY_CONSUMPTION_PERCENT', safetyStockRate: 0.4, minimumOrderQuantity: 1, orderMultiple: 1 }
const catalog = [{ id: 1, name: '품목 A', baseUnit: 'G' }, { id: 2, name: '품목 B', baseUnit: 'ML' }]
const ok = data => Response.json({ data })
const fail = code => Response.json({ code, message: code, errors: [] }, { status: code === 'ENTITLEMENT_REQUIRED' ? 403 : code === 'RESOURCE_NOT_FOUND' ? 404 : 500 })
const field = label => [...target.querySelectorAll('label')].find(node => node.textContent.trim().startsWith(label))?.control
const button = text => [...target.querySelectorAll('button')].find(node => node.textContent === text)
async function fill(label, value) {
  const input = field(label)
  assert.ok(input, label)
  await act(async () => {
    const select = input instanceof window.HTMLSelectElement
    Object.getOwnPropertyDescriptor((select ? window.HTMLSelectElement : window.HTMLInputElement).prototype, 'value').set.call(input, value)
    input.dispatchEvent(new window.Event(select ? 'change' : 'input', { bubbles: true }))
  })
}
async function click(text) { await act(async () => button(text).click()) }
async function mount(t, { closure = false, entitlement = 'ACTIVE', hash = '', count = 2, route } = {}) {
  history.replaceState(null, '', `/stores/21/settings${hash}`)
  const calls = [], unexpected = []
  const account = { accountId: 1, role: 'OWNER', ownerContext: { entitlementState: entitlement } }
  const payload = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  t.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    calls.push([url, options.method])
    if (url.endsWith('/login')) return ok({ accessToken: `test.${payload}.test`, expiresIn: 900 })
    if (url === '/api/auth/me') return ok(account)
    const custom = route?.(url, options)
    if (custom !== undefined) return custom
    if (url.includes('/items?')) {
      const page = Number(new URL(url, location.origin).searchParams.get('page'))
      const all = count === 2 ? catalog : Array.from({ length: count }, (_, i) => ({ id: i + 1, name: `품목 ${i + 1}`, baseUnit: 'G' }))
      return ok({ items: all.slice(page * 100, (page + 1) * 100), totalElements: count })
    }
    if (url.endsWith('/stock-alerts')) return ok({ headerEnabled: true, emailEnabled: false, dailySendAt: '09:00' })
    if (url.endsWith('/reorder-settings')) return ok(options.method === 'PUT' ? JSON.parse(options.body) : initial)
    if (url.endsWith('/turnover-settings')) return ok({ templateCode: 'NET_SALES', customFormula: null })
    if (url.endsWith('/seasons')) return ok({ seasons: [] })
    const date = url.match(/\/usage-days\/([^/]+)\/closure$/)?.[1]
    if (date) return ok({ businessDate: date, closed: false, closedAt: null })
    unexpected.push(url); return fail('INTERNAL_ERROR')
  })
  await signIn('owner', {})
  const root = createRoot(target)
  const render = id => root.render(React.createElement(closure ? UsageClosurePanel : StoreSettingsPage, {
    storeId: id, store: { id, name: '검증점' }, account, onStoreUpdated() {},
  }))
  t.after(async () => { await act(async () => root.unmount()); assert.deepEqual(unexpected, []) })
  await act(async () => render('21'))
  return { calls, store: async id => { await act(async () => render(id)) } }
}

for (const error of [false, true]) test(`추천 저장 ${error ? '실패' : '성공'} 전 품목 왕복 전환을 이벤트에서도 막고 완료 후 해제한다`, async t => {
  let release, saved
  await mount(t, { route: (url, options) => {
    if (url.endsWith('/reorder-settings') && options.method === 'PUT') {
      saved = JSON.parse(options.body)
      return new Promise(resolve => { release = () => resolve(error ? fail('INTERNAL_ERROR') : ok(saved)) })
    }
  } })
  await fill('추천 설정 품목', '1')
  await fill('소비량 참조 기간', '35')
  await click('추천 설정 저장')
  assert.equal(field('추천 설정 품목').disabled, true)
  await fill('추천 설정 품목', '2')
  assert.equal(field('추천 설정 품목').value, '1')
  await fill('추천 설정 품목', '1')
  await act(async () => release())
  assert.equal(field('추천 설정 품목').disabled, false)
  assert.equal(field('소비량 참조 기간').value, '35')
  if (!error) {
    await fill('커버 기간', '9')
    await click('추천 설정 저장')
    assert.equal(saved.lookbackDays, 35)
    assert.equal(saved.coverageDays, 9)
    await act(async () => release())
  }
})

for (const closed of [false, true]) for (const error of [false, true]) test(`${closed ? '마감 해제' : '마감'} ${error ? '실패' : '성공'} 전 업무일 전환을 차단하고 요청 후 해제한다`, async t => {
  let release
  await mount(t, { closure: true, route: (url, options) => {
    if (url.endsWith('/closure') && options.method === 'PUT') return new Promise(resolve => { release = () => resolve(error ? fail('INTERNAL_ERROR') : ok({ businessDate: '2026-12-16', closed: !closed, closedAt: closed ? null : '2026-12-17T00:00:00Z' })) })
    if (url.endsWith('/closure')) return ok({ businessDate: '2026-12-16', closed, closedAt: closed ? '2026-12-17T00:00:00Z' : null })
  } })
  const originalDate = field('마감 업무일').value
  await click(closed ? '소비 마감 해제' : '소비 입력 마감')
  assert.equal(field('마감 업무일').disabled, true)
  await fill('마감 업무일', '2026-12-15')
  assert.equal(field('마감 업무일').value, originalDate)
  await act(async () => release())
  assert.equal(field('마감 업무일').disabled, false)
  assert.ok(button((error ? closed : !closed) ? '소비 마감 해제' : '소비 입력 마감'))
})

for (const source of ['추천', '시즌']) test(`${source} 만료 응답을 다른 품목과 시즌에 공유하고 입력을 보존한다`, async t => {
  const state = await mount(t, { route: (url, options) => {
    if (options.method === 'PUT' && url.endsWith(source === '추천' ? '/reorder-settings' : '/seasons')) return fail('ENTITLEMENT_REQUIRED')
  } })
  await fill('추천 설정 품목', '1')
  await fill('소비량 참조 기간', '44')
  await click(source === '추천' ? '추천 설정 저장' : '시즌 전체 저장')
  assert.equal(field('소비량 참조 기간').value, '44')
  assert.equal(field('소비량 참조 기간').disabled || field('소비량 참조 기간').closest('fieldset').disabled, true)
  assert.equal(button('시즌 추가').closest('fieldset').disabled, true)
  await fill('추천 설정 품목', '2')
  assert.equal(field('소비량 참조 기간').closest('fieldset').disabled, true)
  assert.equal(button('추천 설정 저장'), undefined)
  assert.match(target.textContent, /이용권이 만료/)
  assert.equal(state.calls.filter(([, method]) => method === 'PUT').length, 1)
})

test('마감 만료 이후 업무일을 바꿔도 만료 안내와 쓰기 제한을 유지한다', async t => {
  await mount(t, { closure: true, route: (url, options) => url.endsWith('/closure') && options.method === 'PUT' ? fail('ENTITLEMENT_REQUIRED') : undefined })
  await click('소비 입력 마감')
  await fill('마감 업무일', '2026-12-16')
  assert.equal(button('소비 입력 마감'), undefined)
  assert.match(target.textContent, /만료/)
})

test('첫 결제 전 추천 설정 저장은 허용하고 시즌 쓰기는 제한한다', async t => {
  const state = await mount(t, { entitlement: 'NOT_PURCHASED' })
  await fill('추천 설정 품목', '1')
  await click('추천 설정 저장')
  assert.equal(state.calls.filter(([, method]) => method === 'PUT').length, 1)
  assert.equal(button('시즌 추가').closest('fieldset').disabled, true)
})

test('활성 품목 201개를 세 페이지만 조회해 두 설정 패널에 공유한다', async t => {
  const state = await mount(t, { count: 201 })
  assert.equal(state.calls.filter(([url]) => url.includes('/items?')).length, 3)
  assert.equal(field('추천 설정 품목').options.length, 202)
  assert.equal(field('회전율 품목').options.length, 201)
})

test('공유 목록 실패 후 한 번의 재시도로 두 패널이 복구된다', async t => {
  let broken = true
  const state = await mount(t, { route: url => url.includes('/items?') && broken ? fail('INTERNAL_ERROR') : undefined })
  assert.equal(field('추천 설정 품목'), undefined)
  broken = false
  await click('다시 불러오기')
  assert.ok(field('추천 설정 품목'))
  assert.ok(field('회전율 품목'))
  assert.equal(state.calls.filter(([url]) => url.includes('/items?')).length, 2)
})

for (const source of ['reorder-settings', 'turnover-settings']) for (const method of ['GET', 'PUT']) test(`${source} ${method} 삭제된 품목 404에서 공유 목록을 갱신한다`, async t => {
  let deleted = false
  await mount(t, { route: (url, options) => {
    if (url.endsWith(`/items/1/${source}`) && deleted && options.method === method) return fail('RESOURCE_NOT_FOUND')
    if (url.includes('/items?') && deleted) return ok({ items: [catalog[1]], totalElements: 1 })
  } })
  if (method === 'GET' && source === 'turnover-settings') await fill('회전율 품목', '2')
  if (method === 'PUT' && source === 'reorder-settings') await fill('추천 설정 품목', '1')
  deleted = true
  if (method === 'GET') await fill(source === 'reorder-settings' ? '추천 설정 품목' : '회전율 품목', '1')
  else await click(source === 'reorder-settings' ? '추천 설정 저장' : '회전율 설정 저장')
  assert.equal([...field('추천 설정 품목').options].some(option => option.value === '1'), false)
  assert.equal([...field('회전율 품목').options].some(option => option.value === '1'), false)
})

test('공유 목록 갱신 실패 시 오류를 표시하고 재시도로 삭제 품목을 제거한다', async t => {
  let deleted = false, broken = true
  await mount(t, { route: url => {
    if (url.endsWith('/items/1/reorder-settings') && deleted) return fail('RESOURCE_NOT_FOUND')
    if (url.includes('/items?') && deleted) return broken ? fail('INTERNAL_ERROR') : ok({ items: [catalog[1]], totalElements: 1 })
  } })
  deleted = true
  await fill('추천 설정 품목', '1')
  assert.match(target.textContent, /INTERNAL_ERROR/)
  broken = false
  await click('다시 불러오기')
  assert.equal([...field('추천 설정 품목').options].some(option => option.value === '1'), false)
  assert.equal(field('회전율 품목').value, '2')
})

test('점포 전환 후 이전 공유 목록의 지연 응답을 폐기한다', async t => {
  let release
  const state = await mount(t, { route: url => url.startsWith('/api/stores/21/items?') ? new Promise(resolve => { release = () => resolve(ok({ items: [{ id: 99, name: '이전 점포 품목', baseUnit: 'EA' }], totalElements: 1 })) }) : undefined })
  await state.store('22')
  await act(async () => release())
  assert.doesNotMatch(target.textContent, /이전 점포 품목/)
  assert.ok(field('추천 설정 품목'))
})

for (const hash of ['', '#reorder-settings']) test(`${hash || '일반 설정'} 진입은 렌더 후 필요한 경우에만 한 번 스크롤한다`, async t => {
  const scrolls = []
  window.HTMLElement.prototype.scrollIntoView = function () { scrolls.push(this.id) }
  await mount(t, { hash })
  assert.deepEqual(scrolls, hash ? ['reorder-settings'] : [])
  await fill('추천 설정 품목', '1')
  assert.equal(scrolls.length, hash ? 1 : 0)
})

test('해시 진입의 조회 대기 중 사용자가 스크롤하면 강제 이동을 하지 않는다', async t => {
  let release
  const scrolls = []
  window.HTMLElement.prototype.scrollIntoView = function () { scrolls.push(this.id) }
  await mount(t, { hash: '#reorder-settings', route: url => url.includes('/items?') ? new Promise(resolve => { release = () => resolve(ok({ items: catalog, totalElements: 2 })) }) : undefined })
  window.dispatchEvent(new window.Event('wheel'))
  await act(async () => release())
  assert.deepEqual(scrolls, [])
})
