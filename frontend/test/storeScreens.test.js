import assert from 'node:assert/strict'
import test from 'node:test'
import React from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'

const values = new Map()
globalThis.localStorage = { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, String(value)), removeItem: key => values.delete(key) }
globalThis.window = { addEventListener() {} }
globalThis.location = { pathname: '/stores/21/dashboard', search: '', hash: '', assign() {} }
globalThis.history = { replaceState() {} }
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} close() {} }
if (!globalThis.navigator?.locks) Object.defineProperty(globalThis, 'navigator', {
  configurable: true, value: { locks: { request: (_key, callback) => callback() } },
})

const vite = await createServer({ server: { middlewareMode: true }, appType: 'custom' })
const [{ App }, { StoreDashboardPage }, { StoreSettingsPage }, { StoreOnboardingGuidePage, StoreOnboardingConfirmationButton }, { AppLayout }, { StatusMessage }, { ItemsPage }, { AccountPage }] = await Promise.all([
  vite.ssrLoadModule('/src/app/App.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreDashboardPage.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreSettingsPage.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreOnboardingGuidePage.jsx'),
  vite.ssrLoadModule('/src/components/layout/AppLayout.jsx'),
  vite.ssrLoadModule('/src/components/ui/StatusMessage.jsx'),
  vite.ssrLoadModule('/src/pages/items/ItemsPage.jsx'),
  vite.ssrLoadModule('/src/pages/account/AccountPage.jsx'),
])
const { StoreRouteFrame } = await vite.ssrLoadModule('/src/pages/stores/StoreRouteFrame.jsx')

test('품목 등록은 첫 결제 전 또는 유효 이용권 상태의 점주에게만 표시한다', () => {
  const accounts = [
    [{ role: 'OWNER', ownerContext: { entitlementState: 'NOT_PURCHASED' } }, true],
    [{ role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }, true],
    [{ role: 'OWNER', ownerContext: { entitlementState: 'INACTIVE' } }, false],
    [{ role: 'STAFF', entitlementActive: true, staffContext: { storeId: 21 } }, false],
  ]

  for (const [account, canCreate] of accounts) {
    const html = renderToStaticMarkup(React.createElement(ItemsPage, { account, storeId: '21' }))
    assert.match(html, /품목 목록을 불러오는 중입니다/)
    assert.equal(/<button[^>]*>품목 등록<\/button>/.test(html), canCreate)
  }
})

test('점원 점포 메뉴와 계정 링크는 유효 이용권과 소속 점포를 기준으로 표시한다', () => {
  const account = {
    role: 'STAFF', entitlementActive: true, staffContext: { storeId: 21, canViewDashboard: false },
  }
  const itemsPath = /href="\/stores\/21\/items"/
  const dashboardPath = /href="\/stores\/21\/dashboard"/
  const layout = (staff, storeId) => renderToStaticMarkup(React.createElement(AppLayout, {
    account: staff, storeId, path: `/stores/${storeId}/items`,
  }))
  const accountPage = staff => renderToStaticMarkup(React.createElement(AccountPage, { account: staff }))
  const expired = { ...account, entitlementActive: false }

  assert.match(layout(account, '21'), itemsPath)
  assert.doesNotMatch(layout(account, '21'), dashboardPath)
  assert.match(layout({ ...account, staffContext: { ...account.staffContext, canViewDashboard: true } }, '21'),
    dashboardPath)
  assert.doesNotMatch(layout(account, '22'), /href="\/stores\/22\/items"/)
  assert.doesNotMatch(layout(expired, '21'), itemsPath)
  assert.match(accountPage(account), itemsPath)
  assert.doesNotMatch(accountPage(expired), itemsPath)
})

test('application entrypoint loads with store and billing route modules', () => {
  assert.equal(typeof App, 'function')
})

test('the 3D fallback message uses a non-error warning style and keeps status semantics', () => {
  const html = renderToStaticMarkup(React.createElement(StatusMessage, { warning: true }, '3D 표시를 사용할 수 없습니다. 일반 메뉴를 계속 사용할 수 있습니다.'))
  assert.match(html, /role="status"/)
  assert.match(html, /border-warning-line bg-warning-soft text-warning/)
  assert.doesNotMatch(html, /bg-danger-soft text-danger/)
})

test('대시보드는 조회 전 로딩과 점주 전용 후속 연결 영역을 표시한다', () => {
  const html = renderToStaticMarkup(React.createElement(StoreDashboardPage, { account: { role: 'OWNER' }, store: { name: '테스트점' }, storeId: '21' }))
  assert.match(html, /테스트점/)
  for (const heading of ['월별 운영', '재고 회전율', '일별 소비 입력 마감']) assert.match(html, new RegExp(heading))
  assert.match(html, /월별 통계를 불러오는 중/)
  assert.match(html, /최근 6개월/)
  const staffHtml = renderToStaticMarkup(React.createElement(StoreDashboardPage, { account: { role: 'STAFF' }, storeId: '21' }))
  assert.doesNotMatch(staffHtml, /일별 소비|마감 해제|입력 마감/)
})

test('월별 차트는 품목 기준 단위를 구분하고 빈 기간을 안내한다', async () => {
  const { DashboardMetrics } = await vite.ssrLoadModule('/src/pages/stores/DashboardMetrics.jsx')
  const html = renderToStaticMarkup(React.createElement(DashboardMetrics, { currentMonth: '2026-12', months: [
    { month: '2026-10', revenue: 0, itemSales: [] },
    { month: '2026-11', revenue: -10000, itemSales: [{ itemId: 1, itemName: '같은 이름', unit: 'EA', quantity: -3 }] },
    { month: '2026-12', revenue: 0, itemSales: [{ itemId: 1, itemName: '같은 이름', unit: 'EA', quantity: 0 }, { itemId: 2, itemName: '중량 품목', unit: 'G', quantity: 12 }, { itemId: 3, itemName: '같은 이름', unit: 'ML', quantity: 20 }] },
  ] }))
  assert.match(html, /<canvas/)
  for (const value of ['같은 이름 순판매량 (개)', '중량 품목 순판매량 (g)', '같은 이름 순판매량 (mL)', '12월 매출', '현재 집계 중', '상세 표']) assert.ok(html.includes(value), value)
  assert.doesNotMatch(html, / · #\d+/)
  const empty = renderToStaticMarkup(React.createElement(DashboardMetrics, { months: [{ month: '2026-11', revenue: 0, itemSales: [] }] }))
  assert.match(empty, /집계된 판매 기록이 없습니다/)
  assert.match(empty, /11월 매출/)
})

test('동일 이름 품목은 식별자를 노출하지 않고 각각 차트 지표로 선택할 수 있다', async () => {
  const { DashboardMetrics } = await vite.ssrLoadModule('/src/pages/stores/DashboardMetrics.jsx')
  const html = renderToStaticMarkup(React.createElement(DashboardMetrics, { months: [{ month: '2026-12', revenue: 0, itemSales: [
    { itemId: '9007199254740992', itemName: '동일 품목명', unit: 'EA', quantity: -3 },
    { itemId: '9007199254740993', itemName: '동일 품목명', unit: 'EA', quantity: 5 },
  ] }] }))
  assert.doesNotMatch(html, /900719925474099[23]| · #\d+/)
  assert.equal((html.match(/동일 품목명 순판매량 \(개\)/g) ?? []).length, 2)
  assert.match(html, /<option value="0">동일 품목명/)
  assert.match(html, /<option value="1">동일 품목명/)
})

test('점포 설정은 기본 정보와 회전율 설정의 품목 로딩 상태를 표시한다', () => {
  const html = renderToStaticMarkup(React.createElement(StoreSettingsPage, {
    account: { role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }, storeId: '21',
    store: { id: 21, name: '테스트점', areaCode: 'SEOUL' }, onStoreUpdated() {},
  }))
  assert.match(html, /점포 이름/)
  for (const field of ['행정동 검색', '상권 지역', '시·도', '시·군·구', '읍·면·동', '일매출 구간', '매장 규모']) assert.match(html, new RegExp(field))
  assert.match(html, /<select[^>]*name="areaCode"/)
  assert.match(html, /<span role="status">SEOUL<\/span>/)
  assert.match(html, /지역 해제/)
  assert.match(html, /aria-label="회전율 설정"/)
  assert.match(html, /<h2[^>]*>회전율 설정<\/h2>/)
  assert.match(html, /품목을 불러오는 중입니다/)
  assert.match(html, /aria-label="재고 알림"/)
  assert.match(html, /재고 알림 설정을 불러오는 중입니다/)
  assert.match(html, /aria-label="품목 추천 설정"/)
  assert.match(html, /aria-label="시즌 설정"/)
})

test('점원에게는 점주 전용 재고 알림 설정 패널을 표시하지 않는다', () => {
  const html = renderToStaticMarkup(React.createElement(StoreSettingsPage, {
    account: { role: 'STAFF', staffContext: { storeId: 21 }, entitlementActive: true },
    storeId: '21', store: { id: 21, name: '테스트점' }, onStoreUpdated() {},
  }))
  assert.doesNotMatch(html, /aria-label="재고 알림"/)
  assert.doesNotMatch(html, /aria-label="품목 추천 설정"|aria-label="시즌 설정"/)
})

test('onboarding waits for server checklist before showing completion state', () => {
  const html = renderToStaticMarkup(React.createElement(StoreOnboardingGuidePage, {
    account: { accountId: 'owner-1', role: 'OWNER', entitlementActive: false, ownerContext: { entitlementState: 'NOT_PURCHASED' } }, storeId: '21',
  }))
  assert.match(html, /설정 진행 상태를 불러오는 중입니다/)
  assert.match(html, /이용권 결제/)
  assert.match(html, /첫 결제 전에는 점포 설정과 결제를 이용할 수 있습니다/)
  assert.doesNotMatch(html, /미완료|완료\/5/)
})

test('separates first-payment and expired-entitlement guidance on onboarding', () => {
  const render = entitlementState => renderToStaticMarkup(React.createElement(StoreOnboardingGuidePage, {
    account: { accountId: 'owner-1', role: 'OWNER', entitlementActive: entitlementState === 'ACTIVE', ownerContext: { entitlementState } }, storeId: '21',
  }))
  const inactive = render('INACTIVE')
  const active = render('ACTIVE')

  assert.match(inactive, /이용권이 만료되어 설정 변경이 제한됩니다/)
  assert.match(inactive, /이용권 재결제/)
  assert.doesNotMatch(inactive, /첫 결제 전에는 점포 설정과 결제를 이용할 수 있습니다/)
  assert.doesNotMatch(active, /이용권 결제|이용권 재결제/)
})

test('renders the setup confirmation button before payment and with an active entitlement, but not after expiry', () => {
  const step = { code: 'REORDER_SETTINGS', completedAt: null }
  const render = entitlementState => renderToStaticMarkup(React.createElement(StoreOnboardingConfirmationButton, {
    account: { role: 'OWNER', ownerContext: { entitlementState } },
    step,
    action: { code: null },
    onConfirm() {},
  }))

  assert.match(render('NOT_PURCHASED'), /<button/)
  assert.match(render('ACTIVE'), /<button/)
  assert.equal(render('INACTIVE'), '')
})

test('store layout remains renderable while account restoration is pending', () => {
  const html = renderToStaticMarkup(React.createElement(AppLayout, {
    account: undefined, path: '/stores/21/dashboard', storeId: '21', children: '계정 확인 중',
  }))
  assert.match(html, /계정 확인 중/)
  assert.doesNotMatch(html, /점포 메뉴/)
})

test('점포 확인 중에는 메인 메뉴를 표시하지 않고 사이드바 자리를 유지한다', () => {
  const html = renderToStaticMarkup(React.createElement(StoreRouteFrame, {
    account: { role: 'OWNER' }, path: '/stores/21/dashboard', storeId: '21', page: StoreDashboardPage,
  }))
  assert.match(html, /점포 정보를 확인하는 중입니다/)
  assert.match(html, /app-shell with-navigation/)
  assert.doesNotMatch(html, /aria-label="(?:전체 메뉴|점포 메뉴)(?: 열기)?"/)
})

test('store navigation exposes the documented destinations without duplicating management on the store list', () => {
  const storeHtml = renderToStaticMarkup(React.createElement(AppLayout, {
    account: { role: 'OWNER' }, path: '/stores/21/dashboard', store: { id: 21, name: '테스트점' }, children: null,
  }))
  for (const label of ['품목·재고', '실입고', '판매', '출고', '실사', '발주', '추천', '설정', '첫 설정 안내', '점포 관리']) assert.match(storeHtml, new RegExp(label))
  const listHtml = renderToStaticMarkup(React.createElement(AppLayout, {
    account: { role: 'OWNER' }, path: '/stores', children: null,
  }))
  assert.doesNotMatch(listHtml, /점포 관리/)
})

test.after(async () => { await vite.close() })
