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
const [{ App }, { StoreDashboardPage }, { StoreSettingsPage }, { StoreOnboardingGuidePage, StoreOnboardingConfirmationButton }, { AppLayout }] = await Promise.all([
  vite.ssrLoadModule('/src/app/App.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreDashboardPage.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreSettingsPage.jsx'),
  vite.ssrLoadModule('/src/pages/stores/StoreOnboardingGuidePage.jsx'),
  vite.ssrLoadModule('/src/components/layout/AppLayout.jsx'),
])

test('application entrypoint loads with store and billing route modules', () => {
  assert.equal(typeof App, 'function')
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
