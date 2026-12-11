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
const [{ App }, { StoreDashboardPage }, { StoreSettingsPage }, { StoreOnboardingGuidePage }, { AppLayout }] = await Promise.all([
  vite.ssrLoadModule('/src/app/App.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreDashboardPage.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreSettingsPage.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreOnboardingGuidePage.jsx'),
  vite.ssrLoadModule('/src/components/layout/AppLayout.jsx'),
])

test('application entrypoint loads with store and billing route modules', () => {
  assert.equal(typeof App, 'function')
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

test('월별 차트와 표는 음수·0·빈 월·현재 월과 기준 단위를 표시한다', async () => {
  const { DashboardMetrics } = await vite.ssrLoadModule('/src/pages/stores/DashboardMetrics.jsx')
  const html = renderToStaticMarkup(React.createElement(DashboardMetrics, { currentMonth: '2026-12', months: [
    { month: '2026-10', revenue: 0, itemSales: [] },
    { month: '2026-11', revenue: -10000, itemSales: [{ itemId: 1, itemName: '같은 이름', unit: 'EA', quantity: -3 }] },
    { month: '2026-12', revenue: 0, itemSales: [{ itemId: 1, itemName: '같은 이름', unit: 'EA', quantity: 0 }, { itemId: 2, itemName: '중량 품목', unit: 'G', quantity: 12 }, { itemId: 3, itemName: '같은 이름', unit: 'ML', quantity: 20 }] },
  ] }))
  for (const text of ['-10,000', '-3', 'EA', 'G', 'ML', '집계 중', '2026-10', '월별 매출·품목별 순판매량 상세']) assert.ok(html.includes(text), text)
  assert.match(html, /<canvas/)
  assert.doesNotMatch(html, /<svg/)
  for (const value of ['같은 이름 순판매량', '중량 품목 순판매량', '같은 이름 (EA)', '중량 품목 (G)', '같은 이름 (ML)']) assert.ok(html.includes(value))
  assert.doesNotMatch(html, / · #\d+/)
  assert.match(html, /<table/)
  assert.match(html, /overflow-x-auto/)
  const empty = renderToStaticMarkup(React.createElement(DashboardMetrics, { months: [{ month: '2026-11', revenue: 0, itemSales: [] }] }))
  assert.match(empty, /집계된 판매 기록이 없습니다/)
  assert.match(empty, /2026-11/)
})

test('동일 이름 품목은 식별자를 노출하지 않고 각각의 차트와 표 열을 유지한다', async () => {
  const { DashboardMetrics } = await vite.ssrLoadModule('/src/pages/stores/DashboardMetrics.jsx')
  const html = renderToStaticMarkup(React.createElement(DashboardMetrics, { months: [{ month: '2026-12', revenue: 0, itemSales: [
    { itemId: '9007199254740992', itemName: '동일 품목명', unit: 'EA', quantity: -3 },
    { itemId: '9007199254740993', itemName: '동일 품목명', unit: 'EA', quantity: 5 },
  ] }] }))
  assert.doesNotMatch(html, /900719925474099[23]| · #\d+/)
  assert.equal((html.match(/<figcaption[^>]*>동일 품목명 순판매량 \(EA\)<\/figcaption>/g) ?? []).length, 2)
  assert.equal((html.match(/<th[^>]*>동일 품목명 \(EA\)<\/th>/g) ?? []).length, 2)
  const cells = html.split('<tbody>')[1].split('</tbody>')[0].match(/<td[^>]*>.*?<\/td>/g).map(cell => cell.replace(/<[^>]+>/g, ''))
  assert.deepEqual(cells, ['0', '-3', '5'])
})

test('settings contains only basic store fields', () => {
  const html = renderToStaticMarkup(React.createElement(StoreSettingsPage, {
    account: { role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }, storeId: '21',
    store: { id: 21, name: '테스트점', areaCode: 'SEOUL' }, onStoreUpdated() {},
  }))
  assert.match(html, /점포 이름/)
  for (const field of ['지역 코드', '매출 구간', '매장 규모']) assert.match(html, new RegExp(field))
  assert.doesNotMatch(html, /시즌|품목 추천|회전율 설정|재고 알림/)
})

test('onboarding renders all five static guide steps without server completion controls', () => {
  const html = renderToStaticMarkup(React.createElement(StoreOnboardingGuidePage, {
    account: { accountId: 'owner-1' }, storeId: '21',
  }))
  for (const title of ['점포 등록', '품목·단위 등록', '초기 재고 입력', '발주 설정', '알림 기준 설정']) assert.match(html, new RegExp(title))
  assert.match(html, /미완료/)
  assert.doesNotMatch(html, /확인 완료/)
})

test('store layout remains renderable while account restoration is pending', () => {
  const html = renderToStaticMarkup(React.createElement(AppLayout, {
    account: undefined, path: '/stores/21/dashboard', storeId: '21', children: '계정 확인 중',
  }))
  assert.match(html, /계정 확인 중/)
  assert.doesNotMatch(html, /점포 메뉴/)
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
