import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'
import { dialogHarness } from './support/dialogs.js'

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
const [{ TurnoverPanel }, { App }, { signIn }, { StoreDashboardPage }] = await Promise.all([
  vite.ssrLoadModule('/src/pages/stores/TurnoverPanel.jsx'),
  vite.ssrLoadModule('/src/app/App.jsx'),
  vite.ssrLoadModule('/src/auth/session.js'),
  vite.ssrLoadModule('/src/pages/stores/StoreDashboardPage.jsx'),
])
await dialogHarness(vite, window)
const target = document.getElementById('root')
const rateButtons = () => target.querySelectorAll('.turnover-value button')
const openRate = async index => act(async () => rateButtons()[index].click())
const owner = { accountId: 1, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
const catalog = [{ id: 1, name: '품목 A', baseUnit: 'EA' }, { id: 2, name: '품목 B', baseUnit: 'G' }]
const original = { templateCode: 'CUSTOM', customFormula: 'NET_SALES / 3' }
const ok = data => Response.json({ data })
const fail = (code, status = 403, traceId) =>
    Response.json({ code, message: code, errors: [], traceId }, { status })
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
async function mount(t, { settings = false, staff = false, dashboard = false, save, list, stock, detail, turnover, monthly } = {}) {
  let account = staff ? { accountId: 2, role: 'STAFF', entitlementActive: true, staffContext: { storeId: 21, canViewDashboard: true } } : owner
  const calls = [], unexpected = []
  history.replaceState(null, '', '/stores/21/dashboard')
  const payload = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  t.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    calls.push([url, options.method])
    if (url.endsWith('/login')) return ok({ accessToken: `test.${payload}.test`, expiresIn: 900 })
    if (url === '/api/auth/me') return ok(account)
    if (/\/api\/stores\/\d+\/items\?/.test(url)) return list ? list(url) : ok({ items: catalog, totalElements: 2 })
    if (url.endsWith('/stock')) return stock ? stock(url.split('/')[5])
      : ok({ itemId: url.split('/')[5], version: 3, unit: 'EA', quantity: 17 })
    if (detail && url.endsWith('/items/1')) return ok(catalog[0])
    if (detail && url.includes('/items/1/stock/movements?')) return detail()
    if (url.endsWith('/turnover-settings')) return options.method === 'PUT' ? save(JSON.parse(options.body)) : ok(original)
    if (url.includes('/turnover?')) return turnover ? turnover(url) : ok({ turnover: 0, unit: 'EA', averageClosingStock: 10, netSales: 0, consumptionIssues: 0, numerator: 0, unavailableReason: null })
    if (/\/api\/stores\/\d+\/dashboard/.test(url)) return monthly ? monthly(url) : ok({ months: [{ month: '2026-12', revenue: 123456, itemSales: [] }] })
    unexpected.push(url); return fail('INTERNAL_ERROR', 500)
  })
  await signIn(staff ? 'staff' : 'owner', {})
  const root = createRoot(target)
  t.after(async () => { await act(async () => root.unmount()); assert.deepEqual(unexpected, []) })
  const render = storeId => root.render(React.createElement(staff ? App : dashboard ? StoreDashboardPage : TurnoverPanel,
    staff ? {} : { settings, storeId, account }))
  await act(async () => render('21'))
  const closureCalls = calls.filter(([url]) => url.includes('/usage-days/'))
  assert.equal(closureCalls.length, 0)
  return { calls, account: value => { account = value }, current: () => account,
    store: async id => { await act(async () => render(id)) } }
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
  await mount(t, { settings: true, save: () => { puts++; return fail('ENTITLEMENT_REQUIRED', 403, 'qa-turnover-trace') } })
  await fill('편집 중인 사용자 수식', 'NET_SALES / 2')
  await submit()
  assert.equal(field('편집 중인 사용자 수식').value, 'NET_SALES / 2')
  assert.match(target.querySelector('[aria-label="저장된 회전율 설정"]').textContent, /NET_SALES \/ 3/)
  for (const label of ['편집 중인 수식 템플릿', '편집 중인 사용자 수식']) assert.equal(field(label).disabled, true)
  assert.equal(button('회전율 설정 저장').disabled, true)
  assert.match(target.textContent, /이용권 상태를 확인할 수 없어/)
  assert.match(target.textContent, /qa-turnover-trace/)
  assert.equal(target.querySelectorAll('[role="alert"]').length, 0)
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
    state.account({ ...state.current(), entitlementActive: !expired,
      staffContext: { storeId: 21, canViewDashboard: false } })
    rejected = true
    if (source === '목록') {
      await act(async () => releaseList())
    } else await openRate(1)
    assert.doesNotMatch(target.textContent, /123,456/)
    assert.match(target.textContent, expired ? /이용권 확인 필요/ : /권한 없음/)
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

const normalMetrics = () => ok({ turnover: 7, unit: 'EA', averageClosingStock: 10, netSales: 70, consumptionIssues: 0, numerator: 70 })
test('현재고 한 건이 지연돼도 다른 행과 다음 페이지의 회전율을 중복 없이 표시한다', async t => {
  const items = Array.from({ length: 13 }, (_, i) => ({ ...catalog[0], id: i + 1, name: '품목' + (i + 1) }))
  const gates = items.map(() => Promise.withResolvers())
  const stocks = [], rates = []
  const release = id => gates[id - 1].resolve(ok({ itemId: id, quantity: id * 10, unit: 'EA', version: 1 }))
  await mount(t, { dashboard: true, list: () => ok({ items, totalElements: items.length }),
    stock(id) { stocks.push(Number(id)); return gates[id - 1].promise },
    turnover(url) { rates.push(Number(url.split('/')[5])); return normalMetrics() },
  })
  assert.deepEqual(stocks, [1, 2, 3, 4, 5, 6])
  assert.deepEqual(rates, [1, 2, 3, 4, 5, 6])
  await act(async () => release(2))
  assert.equal(stocks.length, 7)
  const rows = () => [...target.querySelectorAll('.turnover-table tbody tr')].map(row => row.textContent)
  assert.match(rows()[0], /조회 중.*7회/)
  assert.match(rows()[1], /20개.*7회/)
  await act(async () => button('다음').click())
  assert.equal(rateButtons().length, 6)
  await act(async () => { for (let i = 3; i <= items.length; i++) release(i) })
  assert.equal(stocks.length, items.length)
  assert.match(rows()[0], /70개.*7회/)
  await act(async () => release(1))
  assert.deepEqual(rates, Array.from({ length: 12 }, (_, i) => i + 1))
})

test('상세의 새 변동이 반영된 행만 회전율을 갱신하고 같은 버전은 재요청하지 않는다', async t => {
  const rates = []
  let version = 3
  await mount(t, { dashboard: true,
    detail: () => ok({ stock: { itemId: 1, quantity: version === 3 ? 17 : 21, unit: 'EA', version }, items: [] }),
    turnover(url) { rates.push(Number(url.split('/')[5])); return normalMetrics() },
  })
  await act(async () => button('품목 A').click())
  assert.deepEqual(rates, [1, 2])
  version++
  await act(async () => button('새 변동 확인').click())
  assert.match(target.querySelector('.turnover-table tbody tr').textContent, /21개/)
  assert.deepEqual(rates, [1, 2, 1])
  await act(async () => button('새 변동 확인').click())
  assert.deepEqual(rates, [1, 2, 1])
})

for (const staff of [false, true]) {
  const role = staff ? '점원' : '점주'
  test(`품목404 ${role}: 최초 목록 404는 공통 접근 오류로 처리한다`, async t => {
    await mount(t, { staff, dashboard: true, list: () => fail('RESOURCE_NOT_FOUND', 404) })
    assert.match(target.textContent, /화면을 찾을 수 없음/)
    assert.doesNotMatch(target.textContent, /123,456/)
  })
  test(`품목404 ${role}: 일반 회전율 서버 오류와 재시도에서도 월별 통계를 유지한다`, async t => {
    let broken = true
    await mount(t, { staff, dashboard: true, turnover: () => broken ? fail('INTERNAL_ERROR', 500) : normalMetrics() })
    assert.match(target.textContent, /123,456/)
    assert.ok(button('회전율 다시 시도'))
    broken = false
    await act(async () => button('회전율 다시 시도').click())
    assert.match(target.textContent, /123,456/)
    assert.equal(rateButtons()[0].textContent, '7회')
  })
  for (const empty of [false, true]) test(`품목404 ${role}: ${empty ? '전체 삭제 후 빈 상태' : '삭제된 품목 제거와 정상 품목 재조회'}에도 월별 통계를 유지한다`, async t => {
    let lists = 0
    await mount(t, { staff, dashboard: true,
      list: () => ok({ items: ++lists === 1 ? catalog : empty ? [] : [catalog[0]], totalElements: lists === 1 ? 2 : empty ? 0 : 1 }),
      turnover: url => url.includes('/items/2/') ? fail('RESOURCE_NOT_FOUND', 404) : normalMetrics(),
    })
    assert.match(target.textContent, /123,456/)
    assert.match(target.textContent, /품목 B 품목의 회전율을 조회할 수 없습니다/)
    assert.doesNotMatch(target.textContent, /화면을 찾을 수 없음/)
    if (empty) {
      assert.match(target.textContent, /등록된 품목이 없습니다/)
      assert.equal(rateButtons().length, 0)
    } else {
      assert.equal(rateButtons().length, 1)
      assert.equal(rateButtons()[0].getAttribute('aria-label'), '품목 A 회전율 7회')
      assert.equal(rateButtons()[0].textContent, '7회')
    }
  })
  for (const code of ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND']) {
    test(`품목404 ${role}: 목록 재조회 ${code}는 공통 접근 오류로 처리한다`, async t => {
      let lists = 0
      await mount(t, { staff, dashboard: true,
        list: () => ++lists === 1 ? ok({ items: catalog, totalElements: 2 }) : fail(code, code === 'RESOURCE_NOT_FOUND' ? 404 : 403),
        turnover: url => url.includes('/items/2/') ? fail('RESOURCE_NOT_FOUND', 404) : normalMetrics(),
      })
      assert.doesNotMatch(target.textContent, /123,456/)
      assert.equal(rateButtons().length, 0)
      assert.match(target.textContent, code === 'ACCESS_DENIED' ? /권한 없음/
        : code === 'RESOURCE_NOT_FOUND' ? /화면을 찾을 수 없음/ : /이용권 확인 필요/)
    })
  }
  test(`품목404 ${role}: 재조회 오류에도 추적 ID와 지표를 유지하고 재시도로 복구한다`, async t => {
    let lists = 0, broken = true
    const recoveryTrace = staff ? 'turnover-recovery-500' : undefined
    await mount(t, { staff, dashboard: true,
      list: () => {
        if (++lists === 1) return ok({ items: catalog, totalElements: 2 })
        if (!broken) return ok({ items: [catalog[0]], totalElements: 1 })
        if (!recoveryTrace) throw new TypeError('connection lost')
        return fail('INTERNAL_ERROR', 500, recoveryTrace)
      },
      turnover: url => url.includes('/items/2/') ? fail('RESOURCE_NOT_FOUND', 404, 'turnover-lookup-404') : normalMetrics(),
    })
    assert.match(target.textContent, /123,456/)
    assert.match(target.textContent, /활성 품목 목록을 다시 확인하지 못했습니다/)
    const cell = target.querySelector('.turnover-wait')
    const details = [...cell.querySelectorAll('details')]
    assert.equal(details.some(detail => detail.open), false)
    assert.deepEqual(details.map(detail => detail.querySelector('code').textContent),
      ['turnover-lookup-404', ...(recoveryTrace ? [recoveryTrace] : [])])
    for (const alert of cell.querySelectorAll('[role="alert"]')) assert.doesNotMatch(alert.textContent, /turnover-/)
    assert.ok(button('회전율 다시 시도'))
    broken = false
    await act(async () => button('회전율 다시 시도').click())
    assert.equal(rateButtons()[0].getAttribute('aria-label'), '품목 A 회전율 7회')
    assert.equal(rateButtons()[0].textContent, '7회')
  })
}
for (const staff of [false, true]) for (const change of staff ? ['품목', '기간'] : ['품목', '기간', '점포']) for (const late of ['성공', '접근 오류']) {
  test(`품목404 ${staff ? '점원' : '점주'} 재조회 중 ${change} 변경 후 늦은 ${late}를 폐기한다`, async t => {
    let lists = 0, release, removed = false
    const state = await mount(t, { staff, dashboard: true,
      list: () => ++lists === 2 ? new Promise(resolve => { release = () => resolve(late === '성공' ? ok({ items: [], totalElements: 0 }) : fail('RESOURCE_NOT_FOUND', 404)) }) : ok({ items: catalog, totalElements: 2 }),
      turnover: url => removed && url.includes('/stores/21/items/2/') && !url.includes('fromDate=2000') ? fail('RESOURCE_NOT_FOUND', 404) : normalMetrics(),
    })
    await openRate(0)
    removed = true
    await fill('회전율 품목', '2')
    assert.ok(release)
    if (change === '품목') await fill('회전율 품목', '1')
    if (change === '기간') await fill('회전율 시작일', '2000-01-01')
    if (change === '점포') await state.store('22')
    await act(async () => release())
    assert.match(target.textContent, /123,456/)
    assert.equal(rateButtons().length, 2)
    assert.equal(rateButtons()[0].textContent, '7회')
    if (change !== '점포') {
      assert.match(target.textContent, /회전율: 7/)
      assert.equal(field('회전율 품목').options.length, 2)
    } else assert.equal(target.querySelector('dialog[open]'), null)
    assert.doesNotMatch(target.textContent, /화면을 찾을 수 없음|활성 품목 목록을 갱신했습니다|등록된 품목이 없습니다/)
  })
}

test('월별 상세에서 음수·빈 월·같은 이름의 두 수량과 전년 원본을 따로 유지한다', async t => {
  const sales = [
    { itemId: '9007199254740992', itemName: '동일 품목명', unit: 'EA', quantity: -3 },
    { itemId: '9007199254740993', itemName: '동일 품목명', unit: 'EA', quantity: 5 },
  ]
  await mount(t, { dashboard: true, monthly: url => url.includes('fromMonth=') ?
    ok({ months: [{ month: '2025-11', revenue: '9223372036854775807', itemSales: [] }] }) :
    ok({ months: [{ month: '2026-11', revenue: -10000, itemSales: [] }, { month: '2026-12', revenue: 0, itemSales: sales }] }) })
  await act(async () => button('상세 표').click())
  const dialog = target.querySelector('dialog[open]')
  assert.ok(dialog.textContent.includes('9,223,372,036,854,775,807'))
  assert.ok(dialog.textContent.includes('—'))
  await act(async () => {
    const toggled = new Promise(resolve => dialog.querySelector('details').addEventListener('toggle', resolve, { once: true }))
    dialog.querySelector('summary').click()
    await toggled
  })
  const table = dialog.querySelector('[aria-label="월별 통계 표"]')
  assert.deepEqual([...table.querySelectorAll('thead th')].map(th => th.textContent), ['월', '매출 (원)', '동일 품목명 (EA)', '동일 품목명 (EA)'])
  assert.deepEqual([...table.querySelectorAll('tbody td')].map(td => td.textContent), ['-10,000', '0', '0', '0', '-3', '5'])
})

test('전년 자료가 실패해도 조회 기간을 유지하고 전년만 다시 가져온다', async t => {
  let broken = true
  const state = await mount(t, { dashboard: true, monthly: url => {
    if (!url.includes('?')) return ok({ months: [{ month: '2026-12', revenue: 126789, itemSales: [] }] })
    return broken ? fail('INTERNAL_ERROR', 500) : ok({ months: [{ month: '2025-12', revenue: 234567, itemSales: [] }] })
  } })
  assert.match(target.textContent, /126,789/)
  assert.ok(button('전년 다시 조회'))
  broken = false
  await act(async () => button('전년 다시 조회').click())
  assert.equal(state.calls.filter(([url]) => url.endsWith('/dashboard')).length, 1)
  assert.equal(state.calls.filter(([url]) => url.endsWith('dashboard?fromMonth=2025-12&toMonth=2025-12')).length, 2)
  await act(async () => button('상세 표').click())
  assert.match(target.querySelector('dialog').textContent, /234,567/)
})

test('전년 비교에서 접근 거절이 확인되면 월별 수치와 회전율을 모두 지운다', async t => {
  await mount(t, { dashboard: true, monthly: url => url.includes('?') ? fail('ACCESS_DENIED')
    : ok({ months: [{ month: '2026-12', revenue: 126789, itemSales: [] }] }) })
  assert.match(target.textContent, /권한 없음/)
  assert.doesNotMatch(target.textContent, /126,789|판매 상위 품목|재고 회전율/)
})
