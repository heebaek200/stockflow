import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'
import { createRecommendationRequest } from '../src/pages/recommendations/recommendationRequest.js'
import { routes } from '../src/app/routes.js'
import { recentMonths } from '../src/pages/stores/dashboardState.js'

test('요청 중 중복 제출과 입력 변경을 차단하고 조건 변경 즉시 이전 결과를 제거한다', async () => {
  let release, calls = 0
  const r = createRecommendationRequest('21', async (storeId, fields) => { calls++; assert.equal(storeId, '21'); assert.equal(fields.itemId, '1'); return new Promise(resolve => { release = resolve }) })
  await r.run(); assert.equal(calls, 0)
  assert.ok(r.getSnapshot().error.fields.itemId)
  r.change('itemId', '1'); r.change('expectedReceiptOn', '2026-12-20')
  const work = r.run(); await r.run()
  r.change('itemId', '2'); r.change('expectedReceiptOn', '2026-12-21')
  assert.equal(calls, 1)
  assert.deepEqual(r.getSnapshot().fields, { itemId: '1', expectedReceiptOn: '2026-12-20' })
  release({ recommendedQuantity: '0' }); await work
  assert.equal(r.getSnapshot().data.recommendedQuantity, '0')
  r.change('expectedReceiptOn', '2026-12-21'); assert.equal(r.getSnapshot().data, null)
})
for (const failed of [false, true]) test(`점포 전환으로 취소한 요청의 늦은 ${failed ? '오류' : '결과'}를 폐기한다`, async () => {
  let complete
  const r = createRecommendationRequest('21', () => new Promise((resolve, reject) => { complete = () => failed ? reject(new Error('이전 점포 오류')) : resolve({ recommendedQuantity: '999' }) }))
  r.change('itemId', '1')
  const work = r.run(); r.cancel(); complete(); await work
  assert.equal(r.getSnapshot().data, null); assert.equal(r.getSnapshot().error, null)
})
test('실패 후 입력을 유지하고 재시도하며 만료 판정은 조건 변경 후에도 유지한다', async () => {
  let failure = true, calls = 0
  const r = createRecommendationRequest('21', async () => { calls++; if (failure) throw { code: 'ENTITLEMENT_REQUIRED' }; return { recommendedQuantity: '10' } })
  r.change('itemId', '1')
  await r.run()
  assert.equal(r.getSnapshot().fields.itemId, '1')
  r.change('itemId', '2'); failure = false; await r.run()
  assert.equal(calls, 1); assert.equal(r.getSnapshot().denied.code, 'ENTITLEMENT_REQUIRED')
})

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores/21/recommendations' })
const { window } = dom
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? window : window[name] })
}
Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { userAgent: window.navigator.userAgent, locks: { request: (_key, callback) => callback() } } })
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ cacheDir: '../build/issue54-test-cache', server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom' })
const [{ RecommendationsPage }, { signIn }, { requestRecommendation }] = await Promise.all([
  vite.ssrLoadModule('/src/pages/recommendations/RecommendationsPage.jsx'),
  vite.ssrLoadModule('/src/auth/session.js'),
  vite.ssrLoadModule('/src/api/recommendationApi.js'),
])
const { RecommendationHistoryPage } = await vite.ssrLoadModule('/src/pages/recommendations/RecommendationHistoryPage.jsx')
test.after(async () => { await vite.close(); window.close() })
const target = document.getElementById('root')
const catalog = [{ id: 1, name: '품목 A 원두', baseUnit: 'G' }, { id: '9007199254740993', name: '품목 B 우유', baseUnit: 'ML' }]
const settings = { lookbackDays: 28, coverageDays: 7, leadTimeDays: null, shelfLifeDays: 1, forecastBasis: 'DAILY_AVERAGE', safetyStockBasis: 'DAILY_CONSUMPTION_PERCENT', safetyStockRate: JSON.rawJSON('0.4000'), minimumOrderQuantity: 1, orderMultiple: 12 }
const result = (overrides = {}) => ({ id: 1, itemId: 1, calculatedAt: '2026-12-17T03:00:00.123456Z', expectedReceiptOn: '2026-12-20', targetMonth: '2027-01', recommendedQuantity: 108, unit: 'G', sourceType: 'STORE_HISTORY',
  dayTypeDemands: [{ dayType: 'WEEKDAY', estimatedQuantity: JSON.rawJSON('9007199254740993.1234567890123456789') }, { dayType: 'WEEKEND', estimatedQuantity: 0 }, { dayType: 'PUBLIC_HOLIDAY', estimatedQuantity: 10 }],
  warnings: ['PRE_RECEIPT_SHORTAGE', 'EXPIRY_RISK'], explanation: '서버에서 확정한 기본 설명입니다.', aiExplanation: null,
  calculation: { currentStock: 0, expectedCoverageConsumption: JSON.rawJSON('70.0000000000000000001'), expectedAvailableStock: JSON.rawJSON('-0.1234567890123456789'), safetyStock: 4, observedDays: 7, receiptCount: 10, settings, sourceKey: null }, ...overrides })
const ok = (data, status = 200) => Response.json({ data }, { status })
const error = (code, status = 403, errors = []) => Response.json({ code, message: code, errors }, { status })
const field = label => [...target.querySelectorAll('label')].find(node => node.textContent.trim().startsWith(label))?.control
const button = label => [...target.querySelectorAll('button')].find(node => node.textContent === label)
async function fill(label, value) {
  const el = field(label)
  assert.ok(el, label)
  await act(async () => {
    const select = el instanceof window.HTMLSelectElement
    Object.getOwnPropertyDescriptor((select ? window.HTMLSelectElement : window.HTMLInputElement).prototype, 'value').set.call(el, value)
    el.dispatchEvent(new window.Event(select ? 'change' : 'input', { bubbles: true }))
  })
}
async function submit() { await act(async () => target.querySelector('form[aria-label="추천 요청"]').dispatchEvent(new window.Event('submit', { bubbles: true, cancelable: true }))) }
async function mount(t, { entitlement = 'ACTIVE', role = 'OWNER', items = catalog, route, Page = RecommendationsPage } = {}) {
  const account = { accountId: 1, role, ownerContext: { entitlementState: entitlement } }
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  const calls = [], unexpected = []
  t.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    if (url.endsWith('/login')) return ok({ accessToken: `test.${token}.test`, expiresIn: 900 })
    if (url === '/api/auth/me') return ok(account)
    calls.push({ url, method: options.method, body: options.body })
    const custom = route?.(url, options)
    if (custom !== undefined) return custom
    if (url.endsWith('/reorder-settings')) return ok(settings)
    if (url.includes('/recommendations/items?')) return ok({
      items: items.map(({ id, name, baseUnit }) => ({ itemId: id, itemName: name, baseUnit, itemDeletedAt: null })),
      totalElements: items.length, size: 100, page: 0,
    })
    if (url.includes('/items?')) return ok({ items, totalElements: items.length })
    if (url.includes('/order-trend?')) return ok({ unit: 'G', actualOrders: [{ month: recentMonths().toMonth, quantity: 0 }] })
    if (url.endsWith('/recommendations') && options.method === 'POST') return ok(result(), 201)
    unexpected.push(url); return error('INTERNAL_ERROR', 500)
  })
  await signIn('owner', {})
  const root = createRoot(target)
  const render = storeId => root.render(React.createElement(Page, { storeId, account }))
  t.after(async () => { await act(async () => root.unmount()); assert.deepEqual(unexpected, []) })
  await act(async () => render('21'))
  return { calls, store: async id => { await act(async () => render(id)) } }
}

test('서버의 큰 정수·소수 정밀도와 단위를 보존하고 수요 계획·커버 기간 수량을 분리한다', async t => {
  const state = await mount(t, { route: (url, options) => url.endsWith('/recommendations') && options.method === 'POST'
    ? ok(result({ itemId: JSON.rawJSON('9007199254740993'), unit: 'ML', recommendedQuantity: JSON.rawJSON('9223372036854775807') }), 201) : undefined })
  await fill('추천 품목', '9007199254740993'); await fill('예정 입고일', '2026-12-20'); await submit()
  assert.match(state.calls.find(call => call.method === 'POST').body, /"itemId":9007199254740993/)
  const html = target.textContent
  for (const text of ['9,223,372,036,854,775,807 mL', '9,007,199,254,740,993.1234567890123456789 mL', '70.0000000000000000001 mL', '-0.1234567890123456789 mL', '0.4000', '2027-01 수요 계획', '커버 기간 권장 추가 발주량', '매장 소비 이력', '재고 부족', '과잉·폐기 위험', 'AI 설명을 제공할 수 없습니다']) assert.ok(html.includes(text), text)
  assert.equal(state.calls.filter(call => call.url.endsWith('/recommendations')).length, 1)
  assert.ok(state.calls.every(call => !/history|dashboard/.test(call.url)))
  assert.equal(state.calls.filter(call => call.url.includes('/items/9007199254740993/order-trend?')).length, 1)
})
test('현재 추천 원두 5,600g에서 같은 점포의 발주 화면으로 이동하고 발주는 저장하지 않는다', async t => {
  const { calls } = await mount(t, { route: url => url.endsWith('/recommendations')
    ? ok(result({ recommendedQuantity: 5600 }), 201) : undefined })
  const original = location
  let destination
  Object.defineProperty(globalThis, 'location', { configurable: true, value: { assign: url => { destination = url } } })
  t.after(() => Object.defineProperty(globalThis, 'location', { configurable: true, value: original }))
  assert.equal(button('발주 등록으로 이동'), undefined)
  await fill('추천 품목', '1')
  await submit()
  const count = calls.length
  await click('발주 등록으로 이동')
  assert.equal(calls.length, count)
  assert.match(destination, /^\/stores\/21\/orders#recommendation=[\da-f-]+$/)
  const { consumeRecommendationTransfer } = await import('../src/pages/purchase/recommendationTransfer.js')
  assert.deepEqual(consumeRecommendationTransfer(destination.split('=')[1]), {
    accountId: '1', storeId: '21', itemId: '1', unit: 'G', recommendedQuantity: '5600',
  })
})

test('양수인 추천 이력 상세에는 발주 등록 이동 버튼이 없다', async t => {
  const saved = result({ itemName: catalog[0].name, itemDeletedAt: null })
  await mount(t, { Page: RecommendationHistoryPage, route: url => {
    if (url.includes('/recommendations?')) return historyPage([saved])
    if (url.endsWith('/recommendations/1')) return ok(saved)
  } })
  await click('상세 보기')
  assert.ok(target.querySelector('[aria-label="발주 추천 결과"]'))
  assert.equal(button('발주 등록으로 이동'), undefined)
})

for (const unavailable of [false, true]) test(`추천 수량 ${unavailable ? '산출 불가' : '0'}를 구분하고 서버 사유를 표시한다`, async t => {
  await mount(t, { route: (url, options) => url.endsWith('/recommendations') && options.method === 'POST'
    ? ok(result(unavailable ? { id: null, recommendedQuantity: null, sourceType: 'NONE', dayTypeDemands: [], warnings: [], calculation: null, explanation: '매장 이력과 상권 자료가 부족합니다.' } : { recommendedQuantity: 0 }), unavailable ? 200 : 201) : undefined })
  await fill('추천 품목', '1'); await submit()
  const quantity = target.querySelector('[aria-label="권장 추가 발주량"]').textContent
  assert.equal(quantity, unavailable ? '—' : '0 g')
  assert.match(target.textContent, unavailable ? /매장 이력과 상권 자료가 부족/ : /추가 발주가 필요하지 않습니다/)
  assert.equal(button('발주 등록으로 이동'), undefined)
  assert.equal(Boolean(target.querySelector('[aria-label="서버 계산 근거"]')), !unavailable)
})
test('AI 설명은 텍스트로 표시하며 상권 출처·경고와 기본 설명도 유지한다', async t => {
  const ai = '<script>잘못된 수량을 계산하지 않음</script>\n서버 결과를 설명합니다.'
  await mount(t, { route: (url, options) => url.endsWith('/recommendations') && options.method === 'POST'
    ? ok(result({ sourceType: 'AREA_REFERENCE', warnings: ['AREA_ESTIMATE'], aiExplanation: ai }), 201) : undefined })
  await fill('추천 품목', '1'); await submit()
  assert.match(target.textContent, /상권 참고량/)
  assert.ok(target.querySelector('[aria-label="AI 설명"]').textContent.includes(ai))
  assert.match(target.textContent, /서버에서 확정한 기본 설명/)
  assert.equal(target.querySelectorAll('script').length, 0)
  assert.equal(target.querySelector('[aria-label="권장 추가 발주량"]').textContent, '108 g')
})
test('API 실패 시 이전 결과를 숨기고 입력·필드 오류를 유지하며 재시도한다', async t => {
  let broken = false
  await mount(t, { route: (url, options) => url.endsWith('/recommendations') && options.method === 'POST' && broken
    ? error('VALIDATION_FAILED', 400, [{ field: 'expectedReceiptOn', message: '한국 업무일 기준 오늘 이후를 입력해 주세요.' }]) : undefined })
  await fill('추천 품목', '1'); await fill('예정 입고일', '2026-12-20'); await submit()
  await fill('예정 입고일', '2026-12-21')
  assert.equal(target.querySelector('[aria-label="발주 추천 결과"]'), null)
  broken = true; await submit()
  assert.equal(field('예정 입고일').value, '2026-12-21')
  assert.equal(field('추천 품목').value, '1')
  assert.match(target.textContent, /한국 업무일 기준/)
  assert.equal(target.querySelector('[aria-label="발주 추천 결과"]'), null)
  broken = false; await submit(); assert.ok(target.querySelector('[aria-label="발주 추천 결과"]'))
  await fill('추천 품목', '9007199254740993'); assert.equal(target.querySelector('[aria-label="발주 추천 결과"]'), null)
})
test('저장 중 중복 요청과 이벤트를 통한 대상 변경을 차단하고 실패 후 해제한다', async t => {
  let release
  t.after(async () => { if (release) await act(async () => release()) })
  const state = await mount(t, { route: (url, options) => url.endsWith('/recommendations') && options.method === 'POST'
    ? new Promise(resolve => { release = () => resolve(error('INTERNAL_ERROR', 500)) }) : undefined })
  await fill('추천 품목', '1'); await submit(); await submit()
  assert.equal(field('추천 품목').disabled, true); assert.equal(field('예정 입고일').disabled, true)
  const date = field('예정 입고일').value
  await fill('추천 품목', '9007199254740993')
  await fill('예정 입고일', '2026-12-25')
  assert.equal(field('추천 품목').value, '1'); assert.equal(field('예정 입고일').value, date)
  assert.equal(state.calls.filter(call => call.method === 'POST').length, 1)
  await act(async () => release())
  assert.equal(field('추천 품목').disabled, false); assert.equal(field('예정 입고일').disabled, false)
})
for (const code of ['ENTITLEMENT_REQUIRED', 'ACCESS_DENIED', 'RESOURCE_NOT_FOUND']) test(`${code} 응답을 구분해 안내하고 입력을 유지한다`, async t => {
  const state = await mount(t, { route: (url, options) => url.endsWith('/recommendations') && options.method === 'POST' ? error(code, code === 'RESOURCE_NOT_FOUND' ? 404 : 403) : undefined })
  await fill('추천 품목', '1'); await submit()
  assert.equal(field('추천 품목').value, '1')
  assert.match(target.textContent, new RegExp(code === 'ENTITLEMENT_REQUIRED' ? '이용권 확인 필요' : code === 'ACCESS_DENIED' ? '권한 없음' : 'RESOURCE_NOT_FOUND'))
  if (code !== 'RESOURCE_NOT_FOUND') {
    await fill('추천 품목', '9007199254740993'); await submit()
    assert.equal(state.calls.filter(call => call.method === 'POST').length, 1)
  }
})
for (const entitlement of ['NOT_PURCHASED', 'INACTIVE']) test(`${entitlement} 점주는 새 추천 요청을 할 수 없다`, async t => {
  const state = await mount(t, { entitlement })
  await fill('추천 품목', '1'); await submit()
  assert.equal(state.calls.filter(call => call.method === 'POST').length, 0)
  assert.equal(button('발주 추천 받기').disabled, true)
})
test('점원에게 추천 요청과 품목 API를 제공하지 않는다', async t => {
  const state = await mount(t, { role: 'STAFF' })
  assert.match(target.textContent, /권한 없음/)
  assert.equal(target.querySelector('form'), null); assert.equal(state.calls.length, 0)
})
test('빈 품목 및 조회 실패에서 재시도·등록 경로를 제공한다', async t => {
  let broken = true
  const state = await mount(t, { items: [], route: url => url.includes('/items?') && broken ? error('INTERNAL_ERROR', 500) : undefined })
  assert.match(target.textContent, /INTERNAL_ERROR/)
  broken = false; await act(async () => button('품목 다시 불러오기').click())
  assert.match(target.textContent, /등록된 품목이 없습니다/)
  assert.ok(target.querySelector('a[href="/stores/21/items"]'))
  assert.equal(state.calls.filter(call => call.method === 'POST').length, 0)
})
test('점포 변경 후 이전 추천 응답과 품목 목록을 새 점포에 표시하지 않는다', async t => {
  let release
  t.after(async () => { if (release) await act(async () => release()) })
  const state = await mount(t, { route: (url, options) => url.startsWith('/api/stores/21/recommendations') && options.method === 'POST'
    ? new Promise(resolve => { release = () => resolve(ok(result(), 201)) }) : undefined })
  await fill('추천 품목', '1'); await submit()
  await state.store('22'); await act(async () => release())
  assert.equal(field('추천 품목').value, '')
  assert.equal(target.querySelector('[aria-label="발주 추천 결과"]'), null)
})

for (const unavailable of [false, true]) test(`동일 품목의 ML→G 변경을 상세 GET으로 반영하고 ${unavailable ? '산출 불가' : '성공'} 결과와 입고일을 유지한다`, async t => {
  const state = await mount(t, { route: (url, options) => {
    if (url.endsWith('/recommendations') && options.method === 'POST') return ok(result({ itemId: JSON.rawJSON('9007199254740993'), expectedReceiptOn: '2027-01-03', unit: 'G',
      ...(unavailable ? { id: null, recommendedQuantity: null, sourceType: 'NONE', calculation: null, dayTypeDemands: [], explanation: '자료가 부족합니다.' } : {}) }), unavailable ? 200 : 201)
    if (url.endsWith('/items/9007199254740993')) return ok({ ...catalog[1], baseUnit: 'G' })
  } })
  await fill('추천 품목', '9007199254740993'); await fill('예정 입고일', '2027-01-03'); await submit()
  assert.match(field('추천 품목').selectedOptions[0].textContent, /· g$/)
  assert.match(target.querySelector('form').textContent, /기준 단위 g/)
  assert.equal(field('예정 입고일').value, '2027-01-03')
  assert.equal(target.querySelector('[aria-label="권장 추가 발주량"]').textContent, unavailable ? '—' : '108 g')
  assert.equal(state.calls.filter(call => call.method === 'POST').length, 1)
  assert.equal(state.calls.filter(call => call.url.endsWith('/items/9007199254740993')).length, 1)
})

test('품목 상세 갱신 실패·재시도에서도 성공한 추천 결과를 유지하고 POST를 반복하지 않는다', async t => {
  let broken = true
  const state = await mount(t, { route: (url, options) => {
    if (url.endsWith('/recommendations') && options.method === 'POST') return ok(result({ itemId: JSON.rawJSON('9007199254740993'), expectedReceiptOn: '2027-01-03' }), 201)
    if (url.endsWith('/items/9007199254740993')) return broken ? error('INTERNAL_ERROR', 500) : ok({ ...catalog[1], baseUnit: 'G' })
  } })
  await fill('추천 품목', '9007199254740993'); await fill('예정 입고일', '2027-01-03'); await submit()
  assert.match(target.textContent, /최신 품목 정보를 확인하지 못했습니다/)
  const view = target.querySelector('[aria-label="발주 추천 결과"]')
  assert.equal(target.querySelector('[aria-label="권장 추가 발주량"]').textContent, '108 g')
  broken = false
  await act(async () => button('품목 정보 다시 불러오기').click())
  assert.equal(target.querySelector('[aria-label="발주 추천 결과"]'), view)
  assert.match(field('추천 품목').selectedOptions[0].textContent, /· g$/)
  assert.equal(field('예정 입고일').value, '2027-01-03')
  assert.equal(state.calls.filter(call => call.method === 'POST').length, 1)
})

for (const empty of [false, true]) test(`삭제된 품목의 선택만 해제하고 ${empty ? '빈 목록' : '남은 품목'}을 표시하며 입고일을 보존한다`, async t => {
  let deleted = false
  const state = await mount(t, { route: (url, options) => {
    if (url.endsWith('/recommendations') && options.method === 'POST') { deleted = true; return error('RESOURCE_NOT_FOUND', 404) }
    if (url.includes('/items?') && deleted) return ok({ items: empty ? [] : [catalog[1]], totalElements: empty ? 0 : 1 })
  } })
  await fill('추천 품목', '1'); await fill('예정 입고일', '2027-01-03'); await submit()
  assert.equal(field('추천 품목').value, '')
  assert.equal(field('예정 입고일').value, '2027-01-03')
  assert.match(target.textContent, /선택한 품목을 더 이상 사용할 수 없습니다. 다른 품목을 선택해 주세요./)
  assert.equal(button('발주 추천 받기').disabled, true)
  assert.equal([...field('추천 품목').options].some(option => option.value === '1'), false)
  if (empty) assert.match(target.textContent, /등록된 품목이 없습니다/)
  await submit()
  assert.equal(state.calls.filter(call => call.method === 'POST').length, 1)
  assert.equal(state.calls.filter(call => call.url.includes('/items?')).length, 2)
})

test('추천 404 후 목록에 품목이 남아 있으면 기존 오류와 선택을 유지한다', async t => {
  const state = await mount(t, { route: (url, options) => url.endsWith('/recommendations') && options.method === 'POST' ? error('RESOURCE_NOT_FOUND', 404) : undefined })
  await fill('추천 품목', '1'); await fill('예정 입고일', '2027-01-03'); await submit()
  assert.equal(state.calls.filter(call => call.url.includes('/items?')).length, 2)
  assert.equal(field('추천 품목').value, '1')
  assert.equal(field('예정 입고일').value, '2027-01-03')
  assert.match(target.textContent, /RESOURCE_NOT_FOUND/)
  assert.doesNotMatch(target.textContent, /선택한 품목을 더 이상/)
})

for (const code of ['INTERNAL_ERROR', 'RESOURCE_NOT_FOUND', 'ACCESS_DENIED']) test(`404 복구 목록 조회가 ${code}이면 선택을 유지하고 공통 오류·재시도를 제공한다`, async t => {
  let deleted = false, broken = true
  const state = await mount(t, { route: (url, options) => {
    if (url.endsWith('/recommendations') && options.method === 'POST') { deleted = true; return error('RESOURCE_NOT_FOUND', 404) }
    if (url.includes('/items?') && deleted) return broken ? error(code, code === 'INTERNAL_ERROR' ? 500 : code === 'RESOURCE_NOT_FOUND' ? 404 : 403) : ok({ items: [], totalElements: 0 })
  } })
  await fill('추천 품목', '1'); await fill('예정 입고일', '2027-01-03'); await submit()
  assert.equal(field('추천 품목').value, '1')
  assert.equal(field('예정 입고일').value, '2027-01-03')
  assert.doesNotMatch(target.textContent, /선택한 품목을 더 이상/)
  if (code === 'RESOURCE_NOT_FOUND') assert.match(target.textContent, /화면을 찾을 수 없음/)
  if (code === 'ACCESS_DENIED') assert.match(target.textContent, /권한 없음/)
  assert.ok(button('품목 다시 불러오기'))
  broken = false; await act(async () => button('품목 다시 불러오기').click())
  assert.equal(field('추천 품목').value, '')
  assert.match(target.textContent, /선택한 품목을 더 이상/)
  assert.equal(state.calls.filter(call => call.method === 'POST').length, 1)
})

for (const reason of ['매장 소비 이력이 부족하고 비교 가능한 상권 참고량이 없습니다.', '권장 발주량이 저장 가능한 수량 범위를 초과했습니다.']) test(`산출 불가 사유를 단정하지 않고 서버 설명을 표시한다: ${reason}`, async t => {
  await mount(t, { route: (url, options) => url.endsWith('/recommendations') && options.method === 'POST'
    ? ok(result({ id: null, recommendedQuantity: null, sourceType: 'NONE', dayTypeDemands: [], warnings: [], calculation: null, explanation: reason })) : undefined })
  await fill('추천 품목', '1'); await submit()
  assert.match(target.textContent, /출처 산출 불가/)
  assert.match(target.textContent, /수요 계획을 산출할 수 없습니다./)
  assert.doesNotMatch(target.textContent, /산출 근거 부족|수요 계획을 산출할 자료/)
  assert.ok(target.querySelector('[aria-label="서버 기본 설명"]').textContent.includes(reason))
  assert.equal(target.querySelector('[aria-label="권장 추가 발주량"]').textContent, '—')
})

for (const switchStore of [false, true]) test(`품목 상세 지연 중 성공 결과를 보존하고 ${switchStore ? '점포 전환 후 응답을 폐기한다' : 'GET 완료 후 단위만 갱신한다'}`, async t => {
  let release
  t.after(async () => { if (release) await act(async () => release()) })
  const state = await mount(t, { route: (url, options) => {
    if (url.startsWith('/api/stores/21/recommendations') && options.method === 'POST') return ok(result({ itemId: JSON.rawJSON('9007199254740993'), expectedReceiptOn: '2027-01-03' }), 201)
    if (url.endsWith('/items/9007199254740993')) return new Promise(resolve => { release = () => resolve(ok({ ...catalog[1], name: '이전 점포 최신 품목', baseUnit: 'G' })) })
  } })
  await fill('추천 품목', '9007199254740993'); await fill('예정 입고일', '2027-01-03'); await submit()
  const view = target.querySelector('[aria-label="발주 추천 결과"]')
  assert.ok(view); assert.equal(field('추천 품목').value, '9007199254740993')
  assert.equal(field('예정 입고일').value, '2027-01-03')
  assert.equal(target.querySelector('[aria-label="권장 추가 발주량"]').textContent, '108 g')
  await submit(); assert.equal(state.calls.filter(call => call.method === 'POST').length, 1)
  if (switchStore) await state.store('22')
  await act(async () => release())
  if (switchStore) {
    assert.equal(field('추천 품목').value, '')
    assert.equal(target.querySelector('[aria-label="발주 추천 결과"]'), null)
    assert.doesNotMatch(target.textContent, /이전 점포 최신 품목/)
  } else {
    assert.equal(target.querySelector('[aria-label="발주 추천 결과"]'), view)
    assert.match(field('추천 품목').selectedOptions[0].textContent, /· g$/)
    assert.equal(field('예정 입고일').value, '2027-01-03')
  }
})

for (const failed of [false, true]) test(`404 목록 지연 ${failed ? '실패' : '성공'} 시 기존 입력을 보존하고 점포 전환 응답을 폐기한다`, async t => {
  let release, refresh = false
  t.after(async () => { if (release) await act(async () => release()) })
  const state = await mount(t, { route: (url, options) => {
    if (url.startsWith('/api/stores/21/recommendations') && options.method === 'POST') { refresh = true; return error('RESOURCE_NOT_FOUND', 404) }
    if (url.startsWith('/api/stores/21/items?') && refresh) return new Promise(resolve => { release = () => resolve(failed ? error('ACCESS_DENIED', 403) : ok({ items: [], totalElements: 0 })) })
  } })
  await fill('추천 품목', '1'); await fill('예정 입고일', '2027-01-03'); await submit()
  assert.equal(field('추천 품목').value, '1'); assert.equal(field('예정 입고일').value, '2027-01-03')
  assert.equal(field('추천 품목').options.length, 3)
  await state.store('22'); await fill('추천 품목', '1'); await fill('예정 입고일', '2027-01-04')
  await act(async () => release())
  assert.equal(field('추천 품목').value, '1'); assert.equal(field('예정 입고일').value, '2027-01-04')
  assert.doesNotMatch(target.textContent, /선택한 품목을 더 이상|권한 없음|RESOURCE_NOT_FOUND/)
  assert.equal(state.calls.filter(call => call.method === 'POST').length, 1)
})

test('발주 기준 조회를 재시도하고 추천을 받으면 산정 당시의 설정을 우선 표시한다', async t => {
  let failed = true
  const state = await mount(t, { route(url) {
    if (url === '/api/stores/21/items/1/reorder-settings') return failed
      ? error('INTERNAL_ERROR', 500) : ok({ ...settings, coverageDays: 15, orderMultiple: 100 })
  } })
  await fill('추천 품목', '1')
  const preview = () => target.querySelector('[aria-label="발주 기준"]').textContent
  assert.match(preview(), /INTERNAL_ERROR/)
  failed = false
  await act(async () => button('발주 기준 다시 조회').click())
  assert.match(preview(), /커버 기간15일.*안전재고 비율40%.*발주 단위100g/)
  assert.equal(state.calls.filter(call => call.method === 'POST').length, 0)
  await fill('예정 입고일', '2027-01-03')
  await submit()
  assert.match(preview(), /커버 기간7일.*발주 단위12g.*이번 산정/)
  assert.deepEqual(state.calls.filter(call => call.method === 'POST').map(call => JSON.parse(call.body)),
    [{ itemId: 1, expectedReceiptOn: '2027-01-03' }])
  await fill('예정 입고일', '2027-01-04')
  assert.match(preview(), /커버 기간15일/)
  assert.equal(target.querySelector('.recommendation-summary'), null)
})

const click = label => act(async () => button(label).click())
const historyPage = (items, totalElements = items.length) => ok({
  items: items.map(row => ({ itemName: catalog[0].name, itemDeletedAt: null, ...row })), totalElements, size: 20, page: 0,
})

test('추천 이력 경로는 선택 점포를 확인하고 점원의 접근과 API 호출을 차단한다', async t => {
  const path = '/stores/9007199254740993/recommendations/history'
  assert.deepEqual(routes.resolveStoreRoute(path), { storeId: '9007199254740993', screen: 'recommendations/history' })
  assert.equal(routes.storeAccessPath(path, '21'), '/stores')
  const state = await mount(t, { Page: RecommendationHistoryPage, role: 'STAFF' })
  assert.equal(state.calls.length, 0)
  assert.match(target.textContent, /권한 없음/)
})

test('만료 점주도 월별 발주 원본 정수와 현재 월 집계 상태를 확인하고 기간을 변경할 수 있다', async t => {
  const month = recentMonths().toMonth
  const state = await mount(t, { entitlement: 'INACTIVE', route: url => url.includes('/order-trend?')
    ? ok({ unit: 'EA', actualOrders: [{ month: recentMonths().fromMonth, quantity: JSON.rawJSON('9223372036854775807') }, { month, quantity: 0 }] }) : undefined })
  await fill('추천 품목', '1')
  const table = target.querySelector('table').textContent
  assert.match(table, /9,223,372,036,854,775,807개/)
  assert.ok(table.includes(month + ' · 집계 중0개'))
  assert.ok(button('발주 추천 받기').disabled)
  await fill('시작 월', '2020-01')
  await fill('종료 월', '2022-01')
  assert.ok(button('발주 추세 조회').disabled)
  await fill('종료 월', '2021-12')
  await click('발주 추세 조회')
  assert.match(state.calls.at(-1).url, /order-trend\?fromMonth=2020-01&toMonth=2021-12$/)
  assert.ok(state.calls.every(call => call.method === 'GET'))
})

test('발주 추세 품목 선택·차트·상세 표에서 EA를 개로 표시하고 API 수량을 보존한다', async t => {
  const month = '2026-11'
  await mount(t, { items: [{ id: 1, name: 'test2', baseUnit: 'EA' }], route: url => {
    if (url.includes('/order-trend?')) return ok({ unit: 'EA', actualOrders: [{ month, quantity: 11 }] })
    if (url.includes('/recommendations/items?purpose=TREND')) return ok({
      items: [{ itemId: 1, itemName: 'test2', itemDeletedAt: null, baseUnit: 'EA' }],
      totalElements: 1, size: 20, page: 0,
    })
    if (url.endsWith('/recommendations')) return ok(result({ unit: 'EA' }), 201)
  } })
  await fill('추천 품목', '1')
  await submit()
  await click('발주 추세 품목 검색 (삭제 품목 포함)')

  const trendItem = [...field('추세 품목').options].find(option => option.value === '1')
  assert.equal(trendItem.textContent, 'test2 · 개')
  assert.equal(target.querySelector('.trend-values figcaption').textContent, '실제 발주량 (개)')
  assert.equal(target.querySelector('.trend-values canvas').getAttribute('aria-label'), '실제 발주량 (개)')
  assert.equal(target.querySelector('.trend-values thead').textContent, '발주 월실제 발주량 (개)')
  assert.match(target.querySelector('.trend-values tbody').textContent, /11개/)
  assert.doesNotMatch(target.querySelector('.trend-values').textContent, /11 EA/)
})

test('발주 추세는 중량 단위를 g로 표시하고 API 수량을 보존한다', async t => {
  await mount(t, { route: url => {
    if (url.includes('/order-trend?')) return ok({ unit: 'G', actualOrders: [{ month: '2026-11', quantity: 12 }] })
  } })
  await fill('추천 품목', '1')
  await submit()

  assert.equal(target.querySelector('.trend-values figcaption').textContent, '실제 발주량 (g)')
  assert.match(target.querySelector('.trend-values thead').textContent, /실제 발주량 \(g\)/)
  assert.match(target.querySelector('.trend-values tbody').textContent, /12g/)
})

test('단위 혼합 시 기간 변경 안내를 표시하고 이전 품목의 늦은 응답을 폐기한다', async t => {
  let release
  await mount(t, { route: url => {
    if (url.includes('/items/1/order-trend')) return new Promise(resolve => { release = resolve })
    if (url.includes('/order-trend')) return error('VALIDATION_FAILED', 400, [{ field: 'itemId', message: '발주 당시 기준 단위가 없거나 서로 다릅니다.' }])
  } })
  await fill('추천 품목', '1')
  await fill('추천 품목', '9007199254740993')
  await act(async () => release(ok({ unit: 'G', actualOrders: [{ month: '2026-01', quantity: 20 }] })))
  assert.match(target.textContent, /기준 단위가 없거나 서로 다릅니다/)
  assert.match(target.textContent, /기간으로 변경/)
  assert.equal(target.querySelector('table'), null)
})

test('이력 검색은 페이지 이동 시 조건을 보존하고 품목이나 산정 기간이 바뀌면 첫 페이지로 복귀한다', async t => {
  const state = await mount(t, { Page: RecommendationHistoryPage, route: url => url.includes('/recommendations?')
    ? historyPage([result()], 21) : undefined })
  await fill('품목', '1')
  await fill('산정 시작일', '2026-12-01')
  await fill('산정 종료일', '2026-12-18')
  await click('다음')
  assert.match(state.calls.at(-1).url, /page=1&size=20&itemId=1&fromDate=2026-12-01&toDate=2026-12-18$/)
  await fill('산정 종료일', '2026-12-17')
  assert.match(state.calls.at(-1).url, /page=0&size=20&itemId=1/)
  await click('다음')
  await fill('품목', '9007199254740993')
  assert.match(state.calls.at(-1).url, /page=0&size=20&itemId=9007199254740993/)
  const count = state.calls.length
  await fill('산정 시작일', '2026-12-19')
  assert.equal(state.calls.length, count)
  assert.match(target.textContent, /종료일은 시작일보다/)
  await click('검색 조건 초기화')
  assert.match(state.calls.at(-1).url, /recommendations\?page=0&size=20$/)
})

test('만료 점주의 과거 상세는 현재 설정 조회나 재추천 없이 저장된 설정·경고·설명을 보여 준다', async t => {
  const id = JSON.rawJSON('9007199254740993')
  const saved = result({ id, itemName: catalog[0].name, itemDeletedAt: null, unit: 'EA', recommendedQuantity: 0, calculatedAt: '2026-12-16T15:00:00Z' })
  const state = await mount(t, { Page: RecommendationHistoryPage, entitlement: 'INACTIVE', route: url => {
    if (url.includes('/recommendations?')) return historyPage([saved])
    if (url.endsWith('/recommendations/9007199254740993')) return ok({ ...saved, aiExplanation: '저장 당시 설명' })
  } })
  assert.match(target.textContent, /품목 A 원두/)
  assert.match(target.textContent, /0 EA/)
  await click('상세 보기')
  for (const text of ['저장 당시 설명', '0.4000', '폐기 위험', '매장 소비 이력', '0 EA', '기준 단위 EA']) assert.ok(target.textContent.includes(text), text)
  assert.ok(state.calls.every(call => call.method === 'GET' && !call.url.includes('settings')))
  await click('상세 닫기')
  assert.doesNotMatch(target.textContent, /저장 당시 설명/)
})

test('검색 선택지 조회 실패에도 이력 이름을 보존하고 타 점포 상세 오류와 빈 이력을 구분한다', async t => {
  await mount(t, { Page: RecommendationHistoryPage, route: url => {
    if (url.includes('/recommendations/items?')) return error('INTERNAL_ERROR', 500)
    if (url.includes('/recommendations?')) return historyPage(url.includes('fromDate') ? [] : [result()])
    if (url.endsWith('/recommendations/1')) return error('RESOURCE_NOT_FOUND', 404)
  } })
  assert.equal(target.querySelector('article h2').textContent, '품목 A 원두')
  await click('상세 보기')
  assert.match(target.textContent, /현재 점포에서 해당 추천 이력을 확인할 수 없습니다/)
  await fill('산정 시작일', '2026-12-18')
  assert.match(target.textContent, /조회 조건에 해당하는 추천 이력이 없습니다/)
  assert.doesNotMatch(target.textContent, /현재 점포에서/)
})

test('삭제된 두 품목과 재등록한 동명 품목을 목록·상세·검색에서 구분한다', async t => {
  const deleted = '2026-12-17T15:10:00Z'
  const choices = [
    { itemId: 3, itemName: '원두', baseUnit: 'G', itemDeletedAt: null },
    { itemId: 2, itemName: '말차', baseUnit: 'G', itemDeletedAt: deleted },
    { itemId: JSON.rawJSON('9007199254740993'), itemName: '원두', baseUnit: 'G', itemDeletedAt: deleted },
  ]
  const old = result({ ...choices[2], id: 11, unit: 'EA' })
  const state = await mount(t, { Page: RecommendationHistoryPage, route: url => {
    if (url.includes('/recommendations/items?')) return ok({ items: choices, totalElements: 3, size: 100, page: 0 })
    if (url.includes('/recommendations?')) return historyPage(url.includes('itemId=') ? [old] : [old, result(choices[1])])
    if (url.endsWith('/recommendations/11')) return ok(old)
  } })
  const options = field('품목').options
  assert.equal(options[1].textContent, '원두 · G')
  assert.match(options[2].textContent, /말차 \(삭제됨/)
  assert.match(options[3].textContent, /원두 \(삭제됨.*2026\. 12\. 18\./)
  assert.match(target.querySelectorAll('article h2')[1].textContent, /말차 \(삭제됨/)
  await fill('품목', '9007199254740993')
  assert.match(state.calls.at(-1).url, /itemId=9007199254740993$/)
  assert.equal(target.querySelectorAll('article').length, 1)
  await click('상세 보기')
  const detail = target.querySelector('[aria-label="발주 추천 결과"]').textContent
  assert.match(detail, /원두 \(삭제됨.*기준 단위 EA/)
  assert.doesNotMatch(target.textContent, /9007199254740993/)
})

test('점포를 전환하면 이전 점포의 늦은 상세를 폐기한다', async t => {
  let release
  const state = await mount(t, { Page: RecommendationHistoryPage, route: url => {
    if (url.includes('/recommendations?')) return historyPage(url.includes('/21/') ? [result()] : [])
    if (url.endsWith('/recommendations/1')) return new Promise(resolve => { release = resolve })
  } })
  await click('상세 보기')
  await state.store('22')
  await act(async () => release(ok(result({ explanation: '이전 점포 설명' }))))
  assert.doesNotMatch(target.textContent, /이전 점포 설명/)
  assert.match(target.textContent, /조회 조건에 해당하는 추천 이력이 없습니다/)
})

for (const unavailable of [false, true]) test(`월별 실제 발주와 입고일 기준 권장량 ${unavailable ? '산출 불가 사유' : '0'}를 구분한다`, async t => {
  await mount(t, { route: url => {
    if (url.endsWith('/recommendations')) return unavailable
      ? ok(result({ id: null, recommendedQuantity: null, sourceType: 'NONE', calculation: null, dayTypeDemands: [], explanation: '산출 자료 부족' }))
      : ok(result({ recommendedQuantity: 0 }), 201)
    if (url.includes('/order-trend')) return ok({ unit: 'EA', actualOrders: [{ month: '2026-11', quantity: 45 }] })
  } })
  await fill('추천 품목', '1')
  await submit()
  const summary = target.querySelector('[aria-label="발주 추세의 권장 추가 발주량"]')
  assert.match(summary.textContent, /수요 계획 대상 월 · 2027-01/)
  if (!unavailable) assert.match(summary.textContent, /2026-12-20부터 7일간/)
  assert.match(summary.textContent, unavailable ? /—산출 자료 부족/ : /0 G/)
  assert.match(target.querySelector('table').textContent, /45개/)
  await fill('예정 입고일', '2027-02-01')
  assert.equal(target.contains(summary), false)
  assert.match(target.querySelector('table').textContent, /45개/)
})

test('삭제 품목 추세는 신규 추천 선택과 분리하고 다른 품목의 권장량을 숨긴다', async t => {
  const deleted = { itemId: '9007199254740995', itemName: '과거 우유', itemDeletedAt: '2026-12-01T00:00:00Z', baseUnit: 'ML' }
  const state = await mount(t, { route: url => {
    if (url.includes('/recommendations/items?purpose=TREND')) return ok({ items: [deleted], size: 20, totalElements: 1 })
    if (url.includes('/items/9007199254740995/order-trend')) return ok({ unit: 'ML', actualOrders: [{ month: '2026-01', quantity: 70 }] })
  } })
  await fill('추천 품목', '1')
  await submit()
  await click('발주 추세 품목 검색 (삭제 품목 포함)')
  await fill('추세 품목', deleted.itemId)
  assert.match(target.querySelector('table').textContent, /70mL/)
  assert.match(target.querySelector('.trend-values figcaption').textContent, /mL/)
  assert.equal(field('추천 품목').value, '1')
  assert.doesNotMatch(field('추천 품목').textContent, /과거 우유/)
  assert.equal(target.querySelector('[aria-label="발주 추세의 권장 추가 발주량"]'), null)
  assert.equal(state.calls.filter(call => call.method === 'POST').length, 1)
  await fill('추세 품목', '')
  assert.ok(target.querySelector('[aria-label="발주 추세의 권장 추가 발주량"]'))
})

test('이력 품목을 요청한 페이지만 조회하고 마지막 검색어로 첫 페이지부터 다시 찾는다', async t => {
  const state = await mount(t, { Page: RecommendationHistoryPage, route: url => {
    if (url.includes('/recommendations?')) return historyPage([])
    if (url.includes('/recommendations/items?')) return ok({ items: [], size: 20, totalElements: 1000 })
  } })
  const choices = () => state.calls.filter(call => call.url.includes('/recommendations/items?'))
  assert.equal(choices().length, 1)
  await click('다음 품목')
  assert.match(choices().at(-1).url, /purpose=HISTORY&page=1&size=20/)
  await fill('검색할 품목명', '우')
  await fill('검색할 품목명', '우유')
  await act(async () => new Promise(resolve => setTimeout(resolve, 380)))
  assert.equal(choices().length, 3)
  assert.match(decodeURIComponent(choices().at(-1).url), /page=0&size=20&keyword=우유/)
  await click('검색 조건 초기화')
  assert.equal(field('검색할 품목명').value, '')
})

test('추세 품목 검색은 선택을 보존하고 이전 페이지의 늦은 응답을 폐기한다', async t => {
  const selected = { itemId: 1, itemName: '원두', itemDeletedAt: null, baseUnit: 'G' }
  const milk = { itemId: 2, itemName: '우유', itemDeletedAt: null, baseUnit: 'ML' }
  let finishPrevious
  const state = await mount(t, { route: url => {
    if (!url.includes('/recommendations/items?')) return
    const query = new URL(url, location.origin).searchParams
    const page = Number(query.get('page'))
    if (page === 1 && !query.has('keyword')) {
      return new Promise(resolve => {
        finishPrevious = () => resolve(ok({ items: [{ ...milk, itemName: '늦은 응답' }], page, size: 20, totalElements: 21 }))
      })
    }
    return ok({ items: query.has('keyword') ? [milk] : [selected], page, size: 20, totalElements: 21 })
  } })
  await fill('추천 품목', '1')
  await click('발주 추세 품목 검색 (삭제 품목 포함)')
  await fill('추세 품목', '1')
  await click('다음 품목')
  assert.ok(finishPrevious)
  await fill('검색할 품목명', '우유')
  await act(async () => new Promise(resolve => setTimeout(resolve, 380)))
  assert.equal(field('추세 품목').value, '1')
  assert.match(field('추세 품목').textContent, /우유/)
  await act(async () => finishPrevious())
  assert.doesNotMatch(field('추세 품목').textContent, /늦은 응답/)
  await click('다음 품목')
  const queries = state.calls.filter(call => call.url.includes('/recommendations/items?')).map(call => {
    const query = new URL(call.url, location.origin).searchParams
    return [query.get('purpose'), query.get('page'), query.get('size'), query.get('keyword')]
  })
  assert.deepEqual(queries, [
    ['TREND', '0', '20', null], ['TREND', '1', '20', null],
    ['TREND', '0', '20', '우유'], ['TREND', '1', '20', '우유'],
  ])
})

test('월 입력을 지원하지 않아도 잘못된 월과 미래 월은 요청하지 않는다', async t => {
  const state = await mount(t)
  await fill('추천 품목', '1')
  const before = state.calls.length
  for (const value of ['bad', '0999-12', '2025-13', '2025-00', '2025-1', '9999-12']) {
    field('종료 월').type = 'text'
    await fill('종료 월', value)
    assert.ok(button('발주 추세 조회').disabled)
    await act(async () => target.querySelector('form[aria-label="발주 추세 기간"]')
      .dispatchEvent(new window.Event('submit', { bubbles: true, cancelable: true })))
  }
  assert.equal(state.calls.length, before)
  assert.match(target.textContent, /이번 달 이후/)
})
