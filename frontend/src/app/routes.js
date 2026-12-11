/** 점포 경로에서 화면과 점포 식별자를 읽는다. */
export function resolveStoreRoute(pathname) {
  const match = /^\/stores\/([1-9]\d*)\/(dashboard|onboarding|work|items|receipts|sales|issues|stocktakes|orders|recommendations|settings)$/.exec(pathname)
  return match ? { storeId: match[1], screen: match[2] } : undefined
}

/** 한 점포의 체크리스트 완료와 안내 상태로 첫 화면을 반환한다. */
export function storeSelectionPath(storeId, { onboardingComplete, pending = false, skipped = false }) {
  const screen = pending || (!onboardingComplete && !skipped) ? 'onboarding' : 'dashboard'
  return `/stores/${storeId}/${screen}`
}

/** 현재 선택한 점포와 다른 점포별 URL은 점포 목록으로 안내한다. */
export function storeAccessPath(pathname, selectedStoreId) {
  const storeRoute = resolveStoreRoute(pathname)
  if (!storeRoute) return pathname
  return String(selectedStoreId ?? '') === storeRoute.storeId ? pathname : '/stores'
}

/** 점주 로그인 후 첫 대상 점포의 상태에 같은 점포 선택 규칙을 적용한다. */
export function accountHomePath(account, { pending = false, skipped = false } = {}) {
  if (account?.role === 'STAFF' && account.staffContext?.storeId) {
    if (account.entitlementActive && account.staffContext.canViewDashboard) {
      return routes.storeDashboard(account.staffContext.storeId)
    }
    return routes.storeWork(account.staffContext.storeId)
  }
  if (account?.role !== 'OWNER') return routes.account
  const ids = account.ownerContext?.activeStoreIds ?? []
  if (!ids.length) return routes.stores
  if (!account.ownerContext?.onboardingComplete || ids.length === 1) {
    return storeSelectionPath(ids[0], { onboardingComplete: account.ownerContext?.onboardingComplete, pending, skipped })
  }
  return routes.stores
}

/** 점포 화면과 관리 경로를 점주 역할에만 허용한다. */
export function ownerAccessPath(pathname, account) {
  const storeRoute = resolveStoreRoute(pathname)
  if (storeRoute?.screen === 'work' && account?.role === 'OWNER') return routes.account
  const protectedPath = pathname === routes.staff || pathname === routes.stores || pathname === routes.newStore || Boolean(storeRoute)
  return protectedPath && account?.role !== 'OWNER' ? routes.account : pathname
}

/** 메뉴 이동과 현재 화면 선택에서 공통으로 사용하는 경로다. */
export const routes = {
  login: '/login',
  signup: '/signup',
  account: '/account',
  accountPassword: '/account/password',
  billingTest: '/billing-test',
  stores: '/stores',
  staff: '/staff',
  newStore: '/stores/new',
  resolveStoreRoute,
  storeSelectionPath,
  storeAccessPath,
  accountHomePath,
  ownerAccessPath,
  storeDashboard: storeId => `/stores/${storeId}/dashboard`,
  storeWork: storeId => `/stores/${storeId}/work`,
  storeOnboarding: storeId => `/stores/${storeId}/onboarding`,
  storeSettings: storeId => `/stores/${storeId}/settings`,
  billing: '/billing',
  billingReturn: '/billing/return',
}
