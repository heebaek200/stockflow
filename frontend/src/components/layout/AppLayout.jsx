import { routes } from '../../app/routes.js'
import { HeaderNotifications } from './HeaderNotifications.jsx'

/** 여러 페이지에서 공통으로 쓰는 헤더, 메뉴, 본문 영역을 제공한다. */
export function AppLayout({ children, account, path, wide = false, store, storeId: requestedStoreId, notificationsAvailable = true }) {
  const loginLayout = path === routes.login
  const routeStoreId = store?.id ?? requestedStoreId
  // Access-denied staff routes must not build menu links from the requested store URL.
  const storeId = account?.role === 'STAFF' && routeStoreId
    ? account.staffContext?.storeId
    : routeStoreId
  // 세션 복구 중에도 보호 경로의 레이아웃은 안전하게 렌더링한다.
  const selectedStore = Boolean(storeId && account)
  const staffStoreName = account?.role === 'STAFF' && account.entitlementActive
    && String(account.staffContext?.storeId ?? '') === String(storeId) ? account.staffContext?.storeName : undefined
  const currentStoreName = store?.name ?? staffStoreName ?? (selectedStore && account?.role !== 'STAFF' ? `점포 ${storeId}` : undefined)
  const ownerMenu = [
    { label: '대시보드', href: routes.storeDashboard(storeId) },
    { label: '품목·재고', href: routes.storeItems(storeId) },
    { label: '실입고', href: `/stores/${storeId}/receipts` },
    { label: '판매', href: `/stores/${storeId}/sales` },
    { label: '출고', href: `/stores/${storeId}/issues` },
    { label: '실사', href: `/stores/${storeId}/stocktakes` },
    { label: '발주', href: `/stores/${storeId}/orders` },
    { label: '추천', href: `/stores/${storeId}/recommendations` },
    { label: '설정', href: routes.storeSettings(storeId) },
    { label: '인수인계 게시판', href: routes.storeHandover(storeId) },
    { label: '첫 설정 안내', href: routes.storeOnboarding(storeId) },
  ]
  // 점원 메뉴는 최신 계정의 배정 점포 문맥에서만 제공하고 대시보드는 별도 권한을 따른다.
  const menu = !storeId ? [] : account?.role === 'STAFF'
    ? account.entitlementActive && String(account.staffContext?.storeId ?? '') === String(storeId)
      ? [
        { label: '점원 업무', href: routes.storeWork(storeId) },
        ...(account.staffContext?.canViewDashboard ? [ownerMenu[0]] : []),
        ownerMenu[1],
        { label: '인수인계 게시판', href: routes.storeHandover(storeId) },
      ]
      : []
    : ownerMenu

  const isActiveMenuItem = item => {
    if (path === item.href) return true

    // 인수인계 게시판 목록·상세·작성·수정 경로
    if (item.href === routes.storeHandover(storeId)) {
      return path.startsWith(`${item.href}/`)
    }

    // 점원의 실입고·판매·출고·실사 화면은 점원 업무 메뉴에 속한다.
    if (account?.role === 'STAFF' && item.href === routes.storeWork(storeId)) {
      return ['receipts', 'sales', 'issues', 'stocktakes']
          .some(screen => path === `/stores/${storeId}/${screen}`)
    }

    return false
  }

  return (
    <div className="min-h-screen">
      <header className="border-b border-[#dce4dc] bg-white/80">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-4 px-5 py-5">
          <div className="flex min-w-0 flex-wrap items-center gap-5"><a className="text-xl font-bold tracking-tight text-[#193c2b]" href={routes.login}>StockFlow</a>
            {selectedStore && currentStoreName && <span className="max-w-full break-words border-l border-[#dce4dc] pl-5 text-sm font-semibold text-[#405b48]">{currentStoreName}</span>}</div>
          <nav aria-label="계정 메뉴" className="flex flex-wrap gap-5 text-sm font-medium">
            {account?.role === 'OWNER' && <a href={routes.ownerPosts} aria-current={routes.resolveBoardRoute(path) ? 'page' : undefined}>점주 게시판</a>}
            {account?.role === 'OWNER' && <a href={routes.suppliers} aria-current={path === routes.suppliers ? 'page' : undefined}>거래처 관리</a>}
            {account?.role === 'OWNER' && <a href={routes.staff} aria-current={path === routes.staff ? 'page' : undefined}>점원 관리</a>}
            {account ? <>{account.role === 'OWNER' && path !== routes.stores && <a href={routes.stores}>점포 관리</a>}{account.role === 'OWNER' && <a href={routes.billing}>결제·환불</a>}<a href={routes.account}>내 계정</a></>
              : <><a href={routes.login}>로그인</a><a href={routes.signup}>점주 가입</a></>}
          </nav>
          {!loginLayout && selectedStore && <details className="relative md:hidden">
            <summary className="cursor-pointer rounded-lg border border-[#c9d6cb] px-3 py-2 text-sm font-semibold">메뉴</summary>
            <nav aria-label="모바일 점포 메뉴" className="absolute right-0 z-10 mt-2 grid min-w-48 gap-1 rounded-xl border border-[#dce4dc] bg-white p-2 shadow-lg">
              {menu.map(item => <a key={item.href}
                                   aria-current={isActiveMenuItem(item) ? 'page' : undefined}
                                   className="rounded-lg px-3 py-2 text-sm text-[#204d35] hover:bg-[#f5f7f3]"
                                   href={item.href}>{item.label}</a>)}
              {account.role === 'OWNER' && path !== routes.stores && <a className="rounded-lg px-3 py-2 text-sm text-[#204d35] hover:bg-[#f5f7f3]" href={routes.stores}>점포 관리</a>}
            </nav>
          </details>}
          {notificationsAvailable && account?.role === 'OWNER' && <HeaderNotifications key={account.accountId} account={account} store={store} />}
        </div>
      </header>
      {loginLayout ? <div className="mx-auto grid min-h-[calc(100vh-4.5rem)] max-w-5xl grid-cols-1 md:grid-cols-[13rem_minmax(0,1fr)]">
        <nav aria-label="화면 이동" className="hidden border-r border-[#dce4dc] px-5 py-8 md:block">
          <a aria-current="page" className="block rounded-lg bg-[#e8f2e8] px-3 py-2 font-semibold text-[#204d35]" href={routes.login}>로그인</a>
          <a className="mt-2 block rounded-lg px-3 py-2 text-[#204d35] hover:bg-[#f5f7f3]" href={routes.signup}>점주 가입</a>
        </nav><main className="min-w-0 px-5 py-12 sm:px-8 sm:py-16">{children}</main>
      </div> : selectedStore ? <div className="mx-auto grid min-h-[calc(100vh-4.5rem)] max-w-5xl grid-cols-1 md:grid-cols-[13rem_minmax(0,1fr)]">
        <nav aria-label="점포 메뉴" className="hidden border-r border-[#dce4dc] px-5 py-8 md:block">
          {menu.map(item => <a key={item.href} aria-current={isActiveMenuItem(item) ? 'page' : undefined}
            className="mt-1 block rounded-lg px-3 py-2 text-[#204d35] hover:bg-[#f5f7f3]" href={item.href}>{item.label}</a>)}
          {account?.role === 'OWNER' && path !== routes.stores && <a className="mt-6 block border-t border-[#dce4dc] px-3 pt-5 text-sm font-semibold text-[#204d35]" href={routes.stores}>점포 관리</a>}
        </nav><main className="min-w-0 space-y-5 px-5 py-12 sm:px-8 sm:py-16">{children}</main>
      </div> : <main className={`mx-auto ${wide ? 'max-w-5xl' : 'max-w-lg'} px-5 py-12 sm:py-16`}>{children}</main>}
    </div>
  )
}
