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
const [{ App }, { StoreDashboardPage }, { StoreSettingsPage }, { StoreOnboardingGuidePage }, { AppLayout }, { ItemsPage }, { AccountPage }] = await Promise.all([
  vite.ssrLoadModule('/src/app/App.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreDashboardPage.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreSettingsPage.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreOnboardingGuidePage.jsx'),
  vite.ssrLoadModule('/src/components/layout/AppLayout.jsx'),
  vite.ssrLoadModule('/src/pages/items/ItemsPage.jsx'),
  vite.ssrLoadModule('/src/pages/account/AccountPage.jsx'),
])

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

test('application entrypoint loads with store and billing route modules', () => {
  assert.equal(typeof App, 'function')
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

test('dashboard renders the documented analytics wireframe with empty values and no API requests', () => {
  const html = renderToStaticMarkup(React.createElement(StoreDashboardPage, { store: { name: '테스트점' }, storeId: '21' }))
  assert.match(html, /테스트점/)
  for (const heading of ['월별 운영', '재고 회전율', '일별 소비 입력 마감']) assert.match(html, new RegExp(heading))
  assert.match(html, /표시할 데이터가 없습니다/)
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
