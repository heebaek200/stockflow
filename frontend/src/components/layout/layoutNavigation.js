import { t } from '../../i18n/index.js'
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
function accountMenu(account, path) {
  const profile = { label: t("layoutnavigation.myAccount"), href: routes.account, icon: 'user' }
  if (!account) return [
    { label: t("layoutnavigation.signIn"), href: routes.login },
    { label: t("layoutnavigation.ownerSignup"), href: routes.signup },
  ]
  if (account.role !== 'OWNER') return [profile]
  return [
    { label: t("layoutnavigation.ownerBoard"), href: routes.ownerPosts, icon: 'board' },
    { label: t("layoutnavigation.supplierManagement"), href: routes.suppliers, icon: 'truck' },
    { label: t("layoutnavigation.staffManagement"), href: routes.staff, icon: 'people' },
    ...(path === routes.stores ? [] : [{ label: t("layoutnavigation.storeManagement"), href: routes.stores, icon: 'store' }]),
    { label: t("layoutnavigation.paymentsAndRefunds"), href: routes.billing, icon: 'wallet' },
    profile,
  ]
}

/** 데스크톱과 모바일이 같은 업무 목록을 사용한다. 접근 여부는 기존 경로와 화면에서 확인한다. */
function storeGroups(storeId, staff) {
  const base = `/stores/${storeId}`
  const dashboard = { label: t("layoutnavigation.dashboard"), href: routes.storeDashboard(storeId), icon: 'grid' }
  const items = { label: t("layoutnavigation.itemsAndStock"), href: routes.storeItems(storeId), icon: 'box' }
  const handover = { label: t("layoutnavigation.handoverBoard"), href: routes.storeHandover(storeId), icon: 'message' }
  const inventory = { title: t("layoutnavigation.stockOperations"), links: [
    { label: t("layoutnavigation.goodsReceipts"), href: base + '/receipts', icon: 'incoming' },
    { label: t("layoutnavigation.sales"), href: base + '/sales', icon: 'receipt' },
    { label: t("layoutnavigation.stockIssues"), href: base + '/issues', icon: 'outgoing' },
    { label: t("layoutnavigation.stocktakes"), href: base + '/stocktakes', icon: 'list' },
  ] }
  if (staff) return [
    { title: t("layoutnavigation.staffOperations"), links: [
      { label: t("layoutnavigation.staffOperations"), href: routes.storeWork(storeId), icon: 'grid' },
      ...(staff.canViewDashboard ? [dashboard] : []),
      items, handover,
    ] },
    inventory,
  ]
  return [
    { title: t("layoutnavigation.storeOperations"), links: [dashboard, items] },
    inventory,
    { title: t("layoutnavigation.purchaseManagement"), links: [
      { label: t("layoutnavigation.purchaseOrders"), href: base + '/orders', icon: 'cart' },
      { label: t("layoutnavigation.orderRecommendations"), href: routes.storeRecommendations(storeId), icon: 'spark' },
      { label: t("layoutnavigation.recommendationHistory"), href: routes.storeRecommendationHistory(storeId), icon: 'list' },
      { label: t("layoutnavigation.supplier"), href: routes.suppliers, icon: 'truck' },
    ] },
    { title: t("layoutnavigation.storeManagement"), links: [
      handover,
      { label: t("layoutnavigation.staffManagement"), href: routes.staff, icon: 'people' },
      { label: t("layoutnavigation.storeSettings"), href: routes.storeSettings(storeId), icon: 'settings' },
      { label: t("layoutnavigation.initialSetupGuide"), href: routes.storeOnboarding(storeId), icon: 'checklist' },
    ] },
  ]
}

/** 확인된 배정 정보만 사용한다. 거절된 점포 주소로 링크를 만들거나 숨겨진 점포명을 복원하지 않는다. */
export function layoutNavigation({ account, path, store, storeId }) {
  const current = activeDestination(path)
  const links = accountMenu(account, path)
  const requested = store?.id ?? storeId
  const owner = account?.role === 'OWNER'
  const staff = account?.role === 'STAFF' && account.entitlementActive ? account.staffContext : null
  const selected = requested && (owner ? requested : staff?.storeId)
  let groups = []
  let storeName
  if (selected) {
    groups = storeGroups(selected, staff)
    if (owner) storeName = store?.name ?? t("layoutnavigation.store", { v0: selected })
    else if (String(requested) === String(selected)) storeName = staff.storeName
  } else if (owner) {
    groups = [
      { title: t("layoutnavigation.ownerOperations"), links: [
        { label: t("layoutnavigation.selectStore"), href: routes.stores, icon: 'store' },
        ...links.filter(link => [routes.staff, routes.suppliers, routes.ownerPosts].includes(link.href)),
      ] },
      { title: t("layoutnavigation.account"), links: links.filter(link => [routes.billing, routes.account].includes(link.href)) },
    ]
  }
  const active = groups.flatMap(group => group.links).find(link => link.href === current)
    ?? links.find(link => link.href === current)
  return { groups, links, storeName, current, active, storeMenu: Boolean(selected) }
}
