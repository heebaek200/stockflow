/** 점포 경로에서 화면과 점포 식별자를 읽는다. */
export function resolveStoreRoute(pathname) {
  const match = /^\/stores\/([1-9]\d*)\/(dashboard|onboarding|work|items|receipts|sales|issues|stocktakes|orders|recommendations|settings)$/.exec(pathname)
  return match ? { storeId: match[1], screen: match[2] } : undefined
}

/** 로그인 계정의 첫 설정 상태에 따라 점포 선택 후 이동할 경로를 반환한다. */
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

/** 점주 로그인 후 점포 상태에 맞는 첫 화면을 계산한다. */
export function accountHomePath(account, { skipped = false } = {}) {
  if (account?.role !== 'OWNER') return routes.account
  const ids = account.ownerContext?.activeStoreIds ?? []
  if (!ids.length) return routes.stores
  if (!account.ownerContext?.onboardingComplete && !skipped) return `/stores/${ids[0]}/onboarding`
  return ids.length === 1 ? `/stores/${ids[0]}/dashboard` : routes.stores
}

/** 점포 화면과 관리 경로를 점주 역할에만 허용한다. */
export function ownerAccessPath(pathname, account) {
  const protectedPath = pathname === routes.stores || pathname === routes.newStore || Boolean(resolveStoreRoute(pathname))
  return protectedPath && account?.role !== 'OWNER' ? routes.account : pathname
}

/** 메뉴 이동과 현재 화면 선택에서 공통으로 사용하는 경로다. */
export const routes = {
  login: '/login',
  signup: '/signup',
  account: '/account',
  billingTest: '/billing-test',
  stores: '/stores',
  newStore: '/stores/new',
  resolveStoreRoute,
  storeSelectionPath,
  storeAccessPath,
  accountHomePath,
  ownerAccessPath,
  storeDashboard: storeId => `/stores/${storeId}/dashboard`,
  storeOnboarding: storeId => `/stores/${storeId}/onboarding`,
  storeSettings: storeId => `/stores/${storeId}/settings`,
}
  billing: '/billing',
  billingReturn: '/billing/return',
}
