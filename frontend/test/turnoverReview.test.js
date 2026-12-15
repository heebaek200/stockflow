import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores/21/dashboard' })
const { window } = dom
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? window : window[name] })
}
Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { userAgent: window.navigator.userAgent, locks: { request: (_key, callback) => callback() } } })
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} close() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom' })
const [{ TurnoverPanel }, { App }, { signIn }] = await Promise.all([
  vite.ssrLoadModule('/src/pages/stores/TurnoverPanel.jsx'),
  vite.ssrLoadModule('/src/app/App.jsx'),
  vite.ssrLoadModule('/src/auth/session.js'),
])
const target = document.getElementById('root')
const owner = { accountId: 1, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
const catalog = [{ id: 1, name: '품목 A', baseUnit: 'EA' }, { id: 2, name: '품목 B', baseUnit: 'G' }]
const original = { templateCode: 'CUSTOM', customFormula: 'NET_SALES / 3' }
const ok = data => Response.json({ data })
const fail = (code, status = 403) => Response.json({ code, message: code, errors: [] }, { status })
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
async function submit() {
  await act(async () => target.querySelector('form[aria-label="회전율 수식 편집"]').dispatchEvent(new window.Event('submit', { bubbles: true, cancelable: true })))
}
async function mount(t, { settings = false, staff = false, save, list, turnover } = {}) {
  let account = staff ? { accountId: 2, role: 'STAFF', entitlementActive: true, staffContext: { storeId: 21, canViewDashboard: true } } : owner
  const calls = [], unexpected = []
  history.replaceState(null, '', '/stores/21/dashboard')
  const payload = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  t.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    calls.push([url, options.method])
    if (url.endsWith('/login')) return ok({ accessToken: `test.${payload}.test`, expiresIn: 900 })
    if (url === '/api/auth/me') return ok(account)
    if (url.startsWith('/api/stores/21/items?')) return list ? list() : ok({ items: catalog, totalElements: 2 })
    if (url.endsWith('/turnover-settings')) return options.method === 'PUT' ? save(JSON.parse(options.body)) : ok(original)
    if (url.includes('/turnover?')) return turnover ? turnover() : ok({ turnover: 0, unit: 'EA', averageClosingStock: 10, netSales: 0, consumptionIssues: 0, numerator: 0, unavailableReason: null })
    if (url.startsWith('/api/stores/21/dashboard')) return ok({ months: [{ month: '2026-12', revenue: 123456, itemSales: [] }] })
    unexpected.push(url); return fail('INTERNAL_ERROR', 500)
  })
  await signIn(staff ? 'staff' : 'owner', {})
  const root = createRoot(target)
  t.after(async () => { await act(async () => root.unmount()); assert.deepEqual(unexpected, []) })
  await act(async () => root.render(React.createElement(staff ? App : TurnoverPanel, staff ? {} : { settings, storeId: '21', account })))
  return { calls, account: value => { account = value }, current: () => account }
}
test.after(async () => { await vite.close(); window.close() })

test('저장 중 품목 변경과 중복 제출을 차단하고 성공한 수식을 표시한다', async t => {
  let complete, puts = 0
  await mount(t, { settings: true, save: body => { puts++; return new Promise(resolve => { complete = () => resolve(ok(body)) }) } })
  await fill('편집 중인 사용자 수식', 'NET_SALES / 2')
  await submit(); await submit()
  assert.equal(puts, 1)
  assert.equal(field('회전율 품목').disabled, true)
  await fill('회전율 품목', '2')
  assert.equal(field('회전율 품목').value, '1')
  await act(async () => complete())
  assert.match(target.querySelector('[aria-label="저장된 회전율 설정"]').textContent, /NET_SALES \/ 2/)
  assert.equal(field('회전율 품목').disabled, false)
})
test('저장 실패 시 기존 수식·편집값·오류를 보존하고 품목 선택을 복원한다', async t => {
  let complete
  await mount(t, { settings: true, save: () => new Promise(resolve => { complete = () => resolve(fail('INTERNAL_ERROR', 500)) }) })
  await fill('편집 중인 사용자 수식', 'NET_SALES / 2')
  await submit()
  await act(async () => complete())
  assert.match(target.querySelector('[aria-label="저장된 회전율 설정"]').textContent, /NET_SALES \/ 3/)
  assert.equal(field('편집 중인 사용자 수식').value, 'NET_SALES / 2')
  assert.match(target.textContent, /INTERNAL_ERROR/)
  assert.equal(field('회전율 품목').disabled, false)
})
test('저장 시 이용권 만료는 값을 보존하고 다른 품목에서도 반복 PUT을 차단한다', async t => {
  let puts = 0
  await mount(t, { settings: true, save: () => { puts++; return fail('ENTITLEMENT_REQUIRED') } })
  await fill('편집 중인 사용자 수식', 'NET_SALES / 2')
  await submit()
  assert.equal(field('편집 중인 사용자 수식').value, 'NET_SALES / 2')
  assert.match(target.querySelector('[aria-label="저장된 회전율 설정"]').textContent, /NET_SALES \/ 3/)
  for (const label of ['편집 중인 수식 템플릿', '편집 중인 사용자 수식']) assert.equal(field(label).disabled, true)
  assert.equal(button('회전율 설정 저장').disabled, true)
  assert.match(target.textContent, /유효한 이용권이 필요/)
  await submit()
  await fill('회전율 품목', '2')
  assert.equal(field('편집 중인 사용자 수식').disabled, true)
  await submit()
  assert.equal(puts, 1)
})
for (const source of ['목록', '회전율']) for (const expired of [false, true]) {
  test(`${source} ACCESS_DENIED 후 최신 계정으로 ${expired ? '이용권 만료' : '권한 회수'}를 안내하고 월별 지표를 제거한다`, async t => {
    let rejected = false
    let releaseList
    const state = await mount(t, { staff: true,
      list: () => source === '목록' ? new Promise(resolve => { releaseList = () => resolve(fail('ACCESS_DENIED')) }) : ok({ items: catalog, totalElements: 2 }),
      turnover: () => source === '회전율' && !rejected ? ok({ turnover: 0, unit: 'EA', averageClosingStock: 10, netSales: 0, consumptionIssues: 0, numerator: 0 }) : fail('ACCESS_DENIED'),
    })
    assert.match(target.textContent, /123,456/)
    state.account({ ...state.current(), entitlementActive: !expired, staffContext: { storeId: 21, canViewDashboard: false } })
    rejected = true
    if (source === '목록') {
      await act(async () => releaseList())
    } else await fill('회전율 품목', '2')
    assert.doesNotMatch(target.textContent, /123,456/)
    assert.match(target.textContent, expired ? /이용권 만료/ : /권한 없음/)
    assert.equal(button('회전율 다시 시도'), undefined)
  })
}
test('일반 회전율 서버 오류는 공통 권한 화면 없이 다시 시도한다', async t => {
  let broken = true
  await mount(t, { turnover: () => broken ? fail('INTERNAL_ERROR', 500) : ok({ turnover: 0, unit: 'EA', averageClosingStock: 10, netSales: 0, consumptionIssues: 0, numerator: 0 }) })
  assert.ok(button('회전율 다시 시도'))
  broken = false
  await act(async () => button('회전율 다시 시도').click())
  assert.match(target.textContent, /회전율: 0/)
})
test('일반 품목 목록 서버 오류는 품목 다시 시도로 복구한다', async t => {
  let broken = true
  await mount(t, { list: () => broken ? fail('INTERNAL_ERROR', 500) : ok({ items: catalog, totalElements: 2 }) })
  assert.ok(button('품목 다시 시도'))
  broken = false
  await act(async () => button('품목 다시 시도').click())
  assert.ok(field('회전율 품목'))
  assert.match(target.textContent, /회전율: 0/)
})
for (const [raw, displayed] of [['0.3333', '0.3333'], ['3333333333333.3333', '3,333,333,333,333.3333'], ['9007199254740993.5', '9,007,199,254,740,993.5'], ['0', '0'], ['null', '산출 불가']]) {
  test(`숫자 원문 ${raw}의 회전율과 평균 재고를 그대로 표시한다`, async t => {
    await mount(t, { turnover: () => new Response(`{"data":{"turnover":${raw},"averageClosingStock":${raw},"unit":"EA","netSales":9223372036854775807,"consumptionIssues":0,"numerator":null}}`, { headers: { 'Content-Type': 'application/json' } }) })
    assert.match(target.textContent, new RegExp(`회전율: ${displayed.replaceAll('.', '\\.')}`))
    assert.match(target.textContent, /9,223,372,036,854,775,807/)
    assert.ok(target.textContent.includes(raw === 'null' ? '데이터 없음' : `${displayed} EA`))
  })
}
