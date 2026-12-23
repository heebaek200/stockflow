import { routes } from '../../app/routes.js'

/** 하위 화면은 같은 업무의 목록을 선택한다. 다른 점포의 게시판에는 선택 표시를 하지 않는다. */
function activeDestination(path) {
  const handover = routes.resolveHandoverRoute(path)
  if (handover) return routes.storeHandover(handover.storeId)
  if (routes.resolveBoardRoute(path)) return routes.ownerPosts
  if (path === routes.accountPassword) return routes.account
  if (path === routes.newStore) return routes.stores
  if (path === routes.billingReturn || path?.startsWith(routes.billingReturn + '/')) return routes.billing
  return path === '/' ? routes.login : path
}

/** 점포 선택 전에도 사용할 수 있는 계정 메뉴를 구성한다. */
function accountMenu(account, path, storeId, storePending) {
  const profile = { label: '내 계정', href: routes.account, icon: 'user' }
  if (!account) return [
    { label: '로그인', href: routes.login },
    { label: '점주 가입', href: routes.signup },
  ]
  if (account.role !== 'OWNER') return [profile]
  return [
    { label: '점주 게시판', href: routes.ownerPosts, icon: 'board' },
    { label: '거래처 관리', href: storePending ? undefined : routes.storeManagement(routes.suppliers, storeId), icon: 'truck' },
    { label: '점원 관리', href: storePending ? undefined : routes.storeManagement(routes.staff, storeId), icon: 'people' },
    ...(path === routes.stores ? [] : [{ label: '점포 관리', href: routes.stores, icon: 'store' }]),
    { label: '결제·환불', href: routes.billing, icon: 'wallet' },
    profile,
  ]
}

/** 데스크톱과 모바일이 같은 업무 목록을 사용한다. 접근 여부는 기존 경로와 화면에서 확인한다. */
function storeGroups(storeId, staff) {
  const base = `/stores/${storeId}`
  const dashboard = { label: '대시보드', href: routes.storeDashboard(storeId), icon: 'grid' }
  const items = { label: '품목·재고', href: routes.storeItems(storeId), icon: 'box' }
  const handover = { label: '인수인계 게시판', href: routes.storeHandover(storeId), icon: 'message' }
  const inventory = { title: '재고 업무', links: [
    { label: '실입고', href: base + '/receipts', icon: 'incoming' },
    { label: '판매', href: base + '/sales', icon: 'receipt' },
    { label: '출고', href: base + '/issues', icon: 'outgoing' },
    { label: '실사', href: base + '/stocktakes', icon: 'list' },
  ] }
  if (staff) return [
    { title: '점원 업무', links: [
      { label: '점원 업무', href: routes.storeWork(storeId), icon: 'grid' },
      ...(staff.canViewDashboard ? [dashboard] : []),
      items, handover,
    ] },
    inventory,
  ]
  return [
    { title: '점포 운영', links: [dashboard, items] },
    inventory,
    { title: '구매 관리', links: [
      { label: '발주', href: base + '/orders', icon: 'cart' },
      { label: '발주 추천', href: routes.storeRecommendations(storeId), icon: 'spark' },
      { label: '추천 이력', href: routes.storeRecommendationHistory(storeId), icon: 'list' },
      { label: '거래처', href: routes.storeManagement(routes.suppliers, storeId), icon: 'truck' },
    ] },
    { title: '점포 관리', links: [
      handover,
      { label: '점원 관리', href: routes.storeManagement(routes.staff, storeId), icon: 'people' },
      { label: '점포 설정', href: routes.storeSettings(storeId), icon: 'settings' },
      { label: '첫 설정 안내', href: routes.storeOnboarding(storeId), icon: 'checklist' },
    ] },
  ]
}

/** 확인된 배정 정보만 사용한다. 거절된 점포 주소로 링크를 만들거나 숨겨진 점포명을 복원하지 않는다. */
export function layoutNavigation({ account, path, store, storeId, hideWorkMenu = false }) {
  const requested = store?.id ?? storeId
  const owner = account?.role === 'OWNER'
  const staff = account?.role === 'STAFF' && account.entitlementActive ? account.staffContext : null
  const selected = !hideWorkMenu && requested && (owner ? requested : staff?.storeId)
  const ownerStore = owner ? selected : undefined
  const destination = activeDestination(path)
  const current = destination === routes.suppliers || destination === routes.staff
    ? routes.storeManagement(destination, ownerStore) : destination
  const links = accountMenu(account, path, ownerStore, hideWorkMenu)
  let groups = []
  let storeName
  if (selected) {
    groups = storeGroups(selected, staff)
    if (owner) storeName = store?.name ?? `점포 ${selected}`
    else if (String(requested) === String(selected)) storeName = staff.storeName
  } else if (!hideWorkMenu && owner) {
    groups = [
      { title: '점주 업무', links: [
        { label: '점포 선택', href: routes.stores, icon: 'store' },
        ...links.filter(link => [routes.staff, routes.suppliers, routes.ownerPosts].includes(link.href)),
      ] },
      { title: '계정', links: links.filter(link => [routes.billing, routes.account].includes(link.href)) },
    ]
  }
  const active = groups.flatMap(group => group.links).find(link => link.href === current)
    ?? links.find(link => link.href === current)
  return { groups, links, storeName, current, active, storeMenu: Boolean(selected) }
}
