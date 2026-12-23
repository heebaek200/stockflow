/** 점포 경로에서 화면과 점포 식별자를 읽는다. */
export function resolveStoreRoute(pathname) {
  const board = resolveHandoverRoute(pathname)
  if (board) return { storeId: board.storeId, screen: 'handover', boardRoute: board }
  const match = /^\/stores\/([1-9]\d*)\/(dashboard|onboarding|work|items|receipts|sales|issues|stocktakes|orders|recommendations(?:\/history)?|settings)$/.exec(pathname)
  return match ? { storeId: match[1], screen: match[2] } : undefined
}

/** 인수인계 하위 경로와 점포를 문자열로 읽어 큰 식별자의 정밀도를 유지한다. */
export function resolveHandoverRoute(path) {
  const match = /^\/stores\/([1-9]\d*)\/handover-posts(?:\/(new|[1-9]\d*)(\/edit)?)?$/.exec(path)
  if (!match || (match[2] === 'new' && match[3])) return
  return { storeId: match[1], screen: !match[2] ? 'list' : match[2] === 'new' ? 'new' : match[3] ? 'edit' : 'detail',
    postId: match[2] && match[2] !== 'new' ? match[2] : undefined }
}

/** 서버 체크리스트의 완료 여부로 점포 첫 화면을 반환한다. */
export function storeSelectionPath(storeId, { onboardingComplete }) {
  const screen = onboardingComplete ? 'dashboard' : 'onboarding'
  return `/stores/${storeId}/${screen}`
}

/** 현재 선택한 점포와 다른 점포별 URL은 점포 목록으로 안내한다. */
export function storeAccessPath(pathname, selectedStoreId) {
  const storeRoute = resolveStoreRoute(pathname)
  if (!storeRoute) return pathname
  return String(selectedStoreId ?? '') === storeRoute.storeId ? pathname : '/stores'
}

/** 계정 단위 관리 주소에서 점포 메뉴를 복원할 때 사용하는 식별자다. */
export function managementStoreId(pathname, search) {
  if (pathname !== routes.suppliers && pathname !== routes.staff) return null
  const [id, duplicate] = new URLSearchParams(search).getAll('storeId')
  return duplicate === undefined && /^[1-9]\d*$/.test(id ?? '') ? id : null
}

/** 점주 로그인 후 서버 계정 문맥과 활성 점포 수에 따라 첫 화면을 반환한다. */
export function accountHomePath(account) {
  if (account?.role === 'STAFF') return staffHomePath(account)
  if (account?.role !== 'OWNER') return routes.account
  const ids = account.ownerContext?.activeStoreIds ?? []
  if (!ids.length) return routes.stores
  if (!account.ownerContext?.onboardingComplete || ids.length === 1) {
    return storeSelectionPath(ids[0], { onboardingComplete: account.ownerContext?.onboardingComplete })
  }
  return routes.stores
}

/** 점원은 최신 점포 권한에 따라 업무 화면 또는 대시보드로 이동한다. */
export function staffHomePath(account) {
  const context = account?.staffContext
  if (!context?.storeId) return routes.account
  const screen = account.entitlementActive === false || context.canViewDashboard ? 'dashboard' : 'work'
  return screen === 'dashboard' ? routes.storeDashboard(context.storeId) : routes.storeWork(context.storeId)
}

/** 점포 화면과 관리 경로를 점주 역할에만 허용한다. */
export function ownerAccessPath(pathname, account) {
  const storeRoute = resolveStoreRoute(pathname)
  if (storeRoute?.screen === 'handover') return pathname
  if (storeRoute?.screen === 'work' && account?.role === 'OWNER') return routes.account
  const protectedPath = pathname === routes.suppliers || pathname === routes.staff || pathname === routes.stores || pathname === routes.newStore || Boolean(storeRoute)
  return protectedPath && account?.role !== 'OWNER' ? routes.account : pathname
}

/** 메뉴 이동과 현재 화면 선택에서 공통으로 사용하는 경로다. */
export const routes = {
  resolveHandoverRoute,
  storeHandover: storeId => `/stores/${storeId}/handover-posts`,
  ownerPosts: '/owner-posts',
  resolveBoardRoute(path) {
    const match = /^\/owner-posts(?:\/(new|[1-9]\d*)(\/edit)?)?$/.exec(path)
    if (!match || (match[1] === 'new' && match[2])) return
    if (!match[1]) return { screen: 'list' }
    if (match[1] === 'new') return { screen: 'new' }
    return { screen: match[2] ? 'edit' : 'detail', postId: match[1] }
  },
  login: '/login',
  signup: '/signup',
  account: '/account',
  accountPassword: '/account/password',
  billingTest: '/billing-test',
  stores: '/stores',
  staff: '/staff',
  suppliers: '/suppliers',
  storeManagement: (path, storeId) => storeId ? `${path}?storeId=${encodeURIComponent(storeId)}` : path,
  newStore: '/stores/new',
  resolveStoreRoute,
  storeSelectionPath,
  storeAccessPath,
  accountHomePath,
  staffHomePath,
  ownerAccessPath,
  storeDashboard: storeId => `/stores/${storeId}/dashboard`,
  storeItems: storeId => `/stores/${storeId}/items`,
  storeRecommendations: storeId => `/stores/${storeId}/recommendations`,
  storeRecommendationHistory: storeId => `/stores/${storeId}/recommendations/history`,
  storeWork: storeId => `/stores/${storeId}/work`,
  storeOnboarding: storeId => `/stores/${storeId}/onboarding`,
  storeSettings: storeId => `/stores/${storeId}/settings`,
  billing: '/billing',
  billingReturn: '/billing/return',
}
