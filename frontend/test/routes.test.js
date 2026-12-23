import assert from 'node:assert/strict'
import test from 'node:test'
import { managementStoreId, routes } from '../src/app/routes.js'

test('거래처는 점주 관리 경로이고 발주는 점포 경로로 해석한다', () => {
  assert.equal(routes.ownerAccessPath('/suppliers', { role: 'STAFF' }), '/account')
  assert.equal(routes.ownerAccessPath('/suppliers', { role: 'OWNER' }), '/suppliers')
  assert.deepEqual(routes.resolveStoreRoute('/stores/21/orders'), { storeId: '21', screen: 'orders' })
})

test('계정 단위 관리 경로에서만 점포 메뉴 식별자를 읽는다', () => {
  const id = '9223372036854775807'
  for (const path of [routes.suppliers, routes.staff]) {
    assert.equal(routes.storeManagement(path, id), `${path}?storeId=${id}`)
    assert.equal(managementStoreId(path, `?storeId=${id}`), id)
    assert.equal(managementStoreId(path, ''), null)
    assert.equal(managementStoreId(path, '?storeId=21&storeId=22'), null)
    assert.equal(managementStoreId(path, '?storeId=-21'), null)
  }
  assert.equal(managementStoreId('/account', '?storeId=21'), null)
})

test('resolves known store URLs so unsupported screens still pass through store access checks', () => {
  assert.deepEqual(routes.resolveStoreRoute('/stores/27/dashboard'), { storeId: '27', screen: 'dashboard' })
  assert.deepEqual(routes.resolveStoreRoute('/stores/27/onboarding'), { storeId: '27', screen: 'onboarding' })
  assert.deepEqual(routes.resolveStoreRoute('/stores/27/settings'), { storeId: '27', screen: 'settings' })
  assert.deepEqual(routes.resolveStoreRoute('/stores/27/items'), { storeId: '27', screen: 'items' })
  assert.deepEqual(routes.resolveStoreRoute('/stores/27/orders'), { storeId: '27', screen: 'orders' })
  for (const path of ['/stores/0/settings', '/stores/27/missing']) {
    assert.equal(routes.resolveStoreRoute(path), undefined)
  }
})

test('uses server checklist completion even when legacy pending or skipped flags remain', () => {
  assert.equal(routes.storeSelectionPath('27', { onboardingComplete: false, skipped: true }), '/stores/27/onboarding')
  assert.equal(routes.storeSelectionPath('27', { onboardingComplete: true, pending: true }), '/stores/27/dashboard')
})

test('routes an owner login to the setup guide, dashboard, or store selector', () => {
  assert.equal(routes.accountHomePath({ role: 'OWNER', ownerContext: { activeStoreIds: [] } }), '/stores')
  assert.equal(routes.accountHomePath({ role: 'OWNER', ownerContext: { activeStoreIds: [27], onboardingComplete: false } }), '/stores/27/onboarding')
  assert.equal(routes.accountHomePath({ role: 'OWNER', ownerContext: { activeStoreIds: [27], onboardingComplete: true } }), '/stores/27/dashboard')
  assert.equal(routes.accountHomePath({ role: 'OWNER', ownerContext: { activeStoreIds: [27, 28], onboardingComplete: true } }), '/stores')
})

test('routes staff login by entitlement and current dashboard permission', () => {
  assert.equal(routes.accountHomePath({ role: 'STAFF', entitlementActive: false,
    staffContext: { storeId: 8, canViewDashboard: false } }), '/stores/8/dashboard')
  assert.equal(routes.accountHomePath({ role: 'STAFF', entitlementActive: true,
    staffContext: { storeId: 8, canViewDashboard: true } }), '/stores/8/dashboard')
  assert.equal(routes.accountHomePath({ role: 'STAFF', entitlementActive: true,
    staffContext: { storeId: 8, canViewDashboard: false } }), '/stores/8/work')
})

test('routes a single-store owner from server account completion despite legacy browser flags', () => {
  assert.equal(routes.accountHomePath({ role: 'OWNER', ownerContext: { activeStoreIds: [27], onboardingComplete: false } }, { skipped: true }), '/stores/27/onboarding')
  assert.equal(routes.accountHomePath({ role: 'OWNER', ownerContext: { activeStoreIds: [27], onboardingComplete: true } }, { pending: true }), '/stores/27/dashboard')
})

test('routes owners with multiple stores to the store list for per-store checklist selection', () => {
  const account = { role: 'OWNER', ownerContext: { activeStoreIds: [27, 28], onboardingComplete: true } }
  assert.equal(routes.accountHomePath(account), '/stores')
  assert.equal(routes.storeSelectionPath('27', { onboardingComplete: true }), '/stores/27/dashboard')
  assert.equal(routes.storeSelectionPath('28', { onboardingComplete: false }), '/stores/28/onboarding')
})

test('redirects direct store URLs unless that same store was selected', () => {
  assert.equal(routes.storeAccessPath('/stores/27/dashboard', null), '/stores')
  assert.equal(routes.storeAccessPath('/stores/27/dashboard', '28'), '/stores')
  assert.equal(routes.storeAccessPath('/stores/27/dashboard', '27'), '/stores/27/dashboard')
  assert.equal(routes.storeAccessPath('/login', null), '/login')
})

test('provides a separate store registration route', () => {
  assert.equal(routes.newStore, '/stores/new')
})

test('restricts store screens and store management to owners', () => {
  const staff = { role: 'STAFF' }
  const owner = { role: 'OWNER' }
  assert.equal(routes.ownerAccessPath('/stores', staff), '/account')
  assert.equal(routes.ownerAccessPath('/stores/new', staff), '/account')
  assert.equal(routes.ownerAccessPath('/stores/27/dashboard', staff), '/account')
  assert.equal(routes.ownerAccessPath('/stores/27/items', staff), '/account')
  assert.equal(routes.ownerAccessPath('/stores/27/dashboard', owner), '/stores/27/dashboard')
})

test('main 점원 업무 규칙과 거래처·발주 점주 전용 규칙을 함께 보존한다', () => {
  const owner = { role: 'OWNER' }, staff = { role: 'STAFF', entitlementActive: true, staffContext: { storeId: 9, canViewDashboard: false } }
  assert.equal(routes.ownerAccessPath('/stores/9/work', owner), '/account')
  assert.equal(routes.ownerAccessPath('/suppliers', owner), '/suppliers')
  assert.equal(routes.ownerAccessPath('/stores/9/orders', owner), '/stores/9/orders')
  assert.equal(routes.ownerAccessPath('/suppliers', staff), '/account')
  assert.equal(routes.ownerAccessPath('/stores/9/orders', staff), '/account')
  assert.equal(routes.staffHomePath(staff), '/stores/9/work')
  assert.equal(routes.staffHomePath({ ...staff, staffContext: { ...staff.staffContext, canViewDashboard: true } }), '/stores/9/dashboard')
})
