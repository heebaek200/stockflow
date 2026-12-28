import { useCallback, useEffect, useLayoutEffect, useReducer, useRef, useState, useSyncExternalStore } from 'react'
import { bindRequestScope } from '../auth/requestScope.js'
import {
  getSessionSnapshot,
  restoreSession,
  subscribeSession,
} from '../auth/session.js'
import { AppLayout } from '../components/layout/AppLayout.jsx'
import { FormError } from '../components/forms/FormError.jsx'
import { StatusMessage } from '../components/ui/StatusMessage.jsx'
import { Button } from '../components/ui/Button.jsx'
import { AccountPage } from '../pages/account/AccountPage.jsx'
import { getCurrentAccount } from '../api/accountApi.js'
import { AccessErrorPage } from '../pages/AccessErrorPage.jsx'
import { AccountPasswordPage } from '../pages/account/AccountPasswordPage.jsx'
import { BillingPage } from '../pages/billing/BillingPage.jsx'
import { LoginPage } from '../pages/login/LoginPage.jsx'
import { SocialAuthPanel } from '../pages/login/SocialAuthPanel.jsx'
import { NotFoundPage } from '../pages/NotFoundPage.jsx'
import { SignupPage } from '../pages/signup/SignupPage.jsx'
import { StoresPage } from '../pages/stores/StoresPage.jsx'
import { StoreCreatePage } from '../pages/stores/StoreCreatePage.jsx'
import { StoreDashboardPage } from '../pages/stores/StoreDashboardPage.jsx'
import { StoreOnboardingGuidePage } from '../pages/stores/StoreOnboardingGuidePage.jsx'
import { StoreWorkPage } from '../pages/stores/StoreWorkPage.jsx'
import { StoreSettingsPage } from '../pages/stores/StoreSettingsPage.jsx'
import { StoreRouteFrame } from '../pages/stores/StoreRouteFrame.jsx'
import { getSelectedStoreId, markStoreSelected, subscribeStoreSelection } from '../pages/stores/storeSelectionState.js'
import { managementStoreId, routes } from './routes.js'
import { useManagementStore } from './useManagementStore.js'
import { HandoverRouteFrame } from '../pages/board/HandoverRouteFrame.jsx'
import { OwnerBoardPage } from '../pages/board/OwnerBoardPage.jsx'
import { StaffPage } from '../pages/staff/StaffPage.jsx'
import { ItemsPage } from '../pages/items/ItemsPage.jsx'
import { OrdersPage, SuppliersPage } from '../pages/purchase/PurchasePages.jsx'
import { SalesPage } from '../pages/inventory/SalesPage.jsx'
import { IssuesPage } from '../pages/inventory/IssuesPage.jsx'
import { StocktakesPage } from '../pages/inventory/StocktakesPage.jsx'
import { RecommendationsPage } from '../pages/recommendations/RecommendationsPage.jsx'
import { RecommendationHistoryPage } from '../pages/recommendations/RecommendationHistoryPage.jsx'

const publicPaths = ['/', routes.login, routes.signup]
const pages = {
  '/': LoginPage,
  [routes.login]: LoginPage,
  [routes.signup]: SignupPage,
  [routes.account]: AccountPage,
  [routes.accountPassword]: AccountPasswordPage,
  [routes.stores]: StoresPage,
  [routes.newStore]: StoreCreatePage,
  [routes.billing]: BillingPage,
  [routes.staff]: StaffPage,
  [routes.suppliers]: SuppliersPage,
}
const storePages = {
  recommendations: RecommendationsPage,
  'recommendations/history': RecommendationHistoryPage,
  orders: OrdersPage,
  dashboard: StoreDashboardPage,
  onboarding: StoreOnboardingGuidePage,
  settings: StoreSettingsPage,
  work: StoreWorkPage,
  items: ItemsPage,
  sales: SalesPage,
  issues: IssuesPage,
  stocktakes: StocktakesPage,
}

const staffBusinessPath = /^\/stores\/([1-9]\d*)\/(dashboard|onboarding|work|items|receipts|sales|issues|stocktakes|orders|recommendations(?:\/history)?|settings)$/

/** 결제사가 잘못된 주소로 반환해도 로그인 후 결제 화면에서 오류를 안내한다. */
function isBillingReturn(path) {
  return path === routes.billingReturn || path.startsWith(`${routes.billingReturn}/`)
}

/** 로그인 이동과 세션 복구가 같은 경로만 보호하도록 미등록 주소를 구분한다. */
function isProtectedPath(path) {
  if (publicPaths.includes(path)) return false
  return Object.hasOwn(pages, path) || isBillingReturn(path)
    || Boolean(routes.resolveBoardRoute(path)) || Boolean(routes.resolveStoreRoute(path))
}

/** 점포 전환 알림이 오기 전에도 저장·조회 직전에 선택을 확인하고 기존 경로 판정을 다시 실행한다. */
function useOwnerStoreAccess(accountId, storeId) {
  const [, recheckRoute] = useReducer(value => value + 1, 0)
  useLayoutEffect(() => {
    if (!accountId || !storeId) return
    function isCurrent() {
      if (getSelectedStoreId(accountId) === storeId) return true
      recheckRoute()
      return false
    }
    const unbind = bindRequestScope(isCurrent)
    const unsubscribe = subscribeStoreSelection(accountId, isCurrent)
    isCurrent()
    return () => {
      unsubscribe()
      unbind()
    }
  }, [accountId, storeId])
}

/** 현재 경로에 해당하는 페이지를 공통 레이아웃 안에 표시한다. */
export function App() {
  // 인증 확인 중 레이아웃이 재생성되어도 같은 로그인 시도의 입력만 메모리에 보존한다.
  const loginDraft = useRef()
  const auth = useSyncExternalStore(subscribeSession, getSessionSnapshot)
  const pathname = location.pathname
  const [accessError, setAccessError] = useState(null)
  const [staffAccountCheck, setStaffAccountCheck] = useState(null)
  const [staffAccountRetry, setStaffAccountRetry] = useState(0)
  const returnMatch = pathname.match(/^\/billing\/return\/(kakaopay|toss-pay)\/([1-9]\d*)\/result$/)
  const isBillingReturnPath = isBillingReturn(pathname)
  const isInvalidBillingReturn = isBillingReturnPath && !returnMatch
  const publicPage = publicPaths.includes(pathname)
  const authenticatedLanding = auth.status === 'authenticated' && publicPage
  const loginRequired = auth.status === 'anonymous' && auth.generation && isProtectedPath(pathname)
  const requestedPath = loginRequired ? routes.login
    : authenticatedLanding ? routes.accountHomePath(auth.account) : pathname
  const requestedStoreRoute = routes.resolveStoreRoute(requestedPath)
  const isStaffBusinessPath = staffBusinessPath.test(requestedPath)
  // 점원은 업무 경로를 우선 최신 계정 정보로 확인해야 만료와 일반 권한 거절을 구분할 수 있다.
  const authorizedPath = auth.status === 'authenticated' && !(auth.account?.role === 'STAFF' && isStaffBusinessPath)
    ? routes.ownerAccessPath(requestedPath, auth.account) : requestedPath
  const path = auth.status === 'authenticated' && auth.account?.role === 'OWNER'
    ? routes.storeAccessPath(authorizedPath, authenticatedLanding && requestedStoreRoute
      ? requestedStoreRoute.storeId : getSelectedStoreId(auth.account.accountId))
    : authorizedPath
  const storeRoute = routes.resolveStoreRoute(path)
  const requestedManagementStoreId = managementStoreId(path, location.search)
  const managementStore = useManagementStore(
    auth.status === 'authenticated' && auth.account?.role === 'OWNER' ? auth.account.accountId : null,
    auth.generation, requestedManagementStoreId,
  )
  const boardRoute = routes.resolveBoardRoute(path)
  const isStoreBusinessPath = staffBusinessPath.test(path)
  const protectedPath = isProtectedPath(path)

  const staffRouteKey = `${auth.generation ?? ''}:${path}`
  const refreshStaffAccount = useCallback(async signal => {
    const routeKey = staffRouteKey
    setStaffAccountCheck({ routeKey, status: 'loading', account: null, error: null })
    try {
      const currentAccount = await getCurrentAccount({ signal })
      if (location.pathname !== path || getSessionSnapshot().generation !== auth.generation) return null
      setStaffAccountCheck({ routeKey, status: 'loaded', account: currentAccount, error: null })
      return currentAccount
    } catch (error) {
      if (location.pathname === path && getSessionSnapshot().generation === auth.generation) {
        setStaffAccountCheck({ routeKey, status: 'failed', account: null, error })
      }
      throw error
    }
  }, [auth.generation, path, staffRouteKey])

  useEffect(() => {
    if (!isStoreBusinessPath || auth.status !== 'authenticated' || auth.account?.role !== 'STAFF') {
      setStaffAccountCheck(null)
      return
    }
    const controller = new AbortController()
    void refreshStaffAccount(controller.signal).catch(error => {
      if (!controller.signal.aborted && ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(error?.code)) setAccessError(error)
    })
    return () => controller.abort()
  }, [auth.account?.role, auth.status, isStoreBusinessPath, refreshStaffAccount, staffAccountRetry])

  const currentStaffAccount = staffAccountCheck?.routeKey === staffRouteKey ? staffAccountCheck.account : null
  const staffAccountLoadError = staffAccountCheck?.routeKey === staffRouteKey && staffAccountCheck.status === 'failed'
    ? staffAccountCheck.error : null
  const staffBusinessAccessError = (() => {
    if (!isStoreBusinessPath || auth.account?.role !== 'STAFF' || !currentStaffAccount) return null
    const match = path.match(staffBusinessPath)
    const routeStoreId = match?.[1]
    // 다른 점포 여부를 먼저 확인해 타 점포에 만료 상태를 노출하지 않는다.
    if (currentStaffAccount.role !== 'STAFF' || String(currentStaffAccount.staffContext?.storeId ?? '') !== routeStoreId) {
      return { code: 'ACCESS_DENIED' }
    }
    // 소속 점원은 기능별 권한보다 이용권 만료 안내를 먼저 받는다.
    if (currentStaffAccount.entitlementActive === false) return { code: 'ENTITLEMENT_REQUIRED' }
    if (path.endsWith('/dashboard') && !currentStaffAccount.staffContext?.canViewDashboard) return { code: 'ACCESS_DENIED' }
    // 점원은 구현된 업무 화면을 사용할 수 있고 대시보드는 별도 권한을 따른다.
    const staffScreens = new Set(['work', 'dashboard', 'items', 'receipts', 'sales', 'issues', 'stocktakes'])
    if (!staffScreens.has(match?.[2])) return { code: 'ACCESS_DENIED' }
    return null
  })()

  const reportApiError = useCallback(error => {
    if (error?.status === 401 || error?.code === 'UNAUTHENTICATED') return
    if (!['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(error?.code)) return
    if (error.code === 'ACCESS_DENIED' && isStoreBusinessPath && auth.account?.role === 'STAFF') {
      void refreshStaffAccount().then(current => {
        if (current) setAccessError(current.entitlementActive ? error : { code: 'ENTITLEMENT_REQUIRED', traceId: error.traceId })
      }).catch(() => setAccessError(error))
      return
    }
    setAccessError(error)
  }, [auth.account?.role, isStoreBusinessPath, refreshStaffAccount])

  useEffect(() => { setAccessError(null) }, [path, auth.generation])

  useEffect(() => {
    if (auth.status === 'authenticated' || !publicPage) loginDraft.current = undefined
  }, [auth.status, publicPage])

  useEffect(() => {
    if ((auth.status === 'checking' && !auth.error)
      || (protectedPath && auth.status === 'anonymous' && !auth.generation)
      || (auth.status !== 'social' && location.pathname === routes.account && !auth.generation)) {
      void restoreSession().catch(() => {})
    }
  }, [auth.error, auth.generation, auth.recovery, auth.status, protectedPath])
  useEffect(() => { if (location.pathname !== path) history.replaceState(null, '', path) }, [path])
  useEffect(() => {
    if (path !== routes.newStore && !['recommendations', 'recommendations/history'].includes(storeRoute?.screen)) return
    // 방문 기록 캐시가 이전 계정의 추천이나 이미 처리한 점포 등록 입력을 되살리지 않도록 한다.
    function recheckAccess(event) {
      if (event.persisted) location.reload()
    }
    window.addEventListener('pageshow', recheckAccess)
    return () => window.removeEventListener('pageshow', recheckAccess)
  }, [path, storeRoute?.screen])
  useLayoutEffect(() => {
    if (authenticatedLanding && auth.account?.role === 'OWNER' && requestedStoreRoute) {
      markStoreSelected(auth.account.accountId, requestedStoreRoute.storeId)
    }
  }, [auth.account?.accountId, authenticatedLanding, requestedStoreRoute?.storeId])
  // 인수인계는 별도 접근 경계에서 편집 내용을 폐기하고 권한 안내를 표시한다.
  useOwnerStoreAccess(auth.status === 'authenticated' && auth.account?.role === 'OWNER' ? auth.account.accountId : null,
    storeRoute?.screen === 'handover' ? null : storeRoute?.storeId)

  const Page = isBillingReturnPath && path === pathname ? BillingPage
    : boardRoute ? OwnerBoardPage
    : storeRoute ? storePages[storeRoute.screen] ?? NotFoundPage : pages[path] ?? NotFoundPage
  const confirmedHandoverDenial = storeRoute?.screen === 'handover' && auth.error?.code === 'ACCESS_DENIED'
  const checking = auth.status === 'checking' || (protectedPath && auth.status !== 'authenticated')
    || (isStoreBusinessPath && auth.account?.role === 'STAFF'
      && (staffAccountCheck?.routeKey !== staffRouteKey || staffAccountCheck.status === 'loading'))
  if (storeRoute?.screen === 'handover' && !checking) {
    return <HandoverRouteFrame key={`${auth.generation}:${storeRoute.storeId}`} account={auth.account}
      storeId={storeRoute.storeId} path={path} boardRoute={storeRoute.boardRoute} notice={auth.notice} />
  }
  if (storeRoute && !checking && auth.account?.role === 'OWNER') {
    return <StoreRouteFrame key={`${auth.account.accountId}:${storeRoute.storeId}`} account={auth.account}
      path={path} storeId={storeRoute.storeId} page={Page} notice={auth.notice} />
  }
  const layoutAccount = currentStaffAccount ?? auth.account
  const hideStoreName = isStoreBusinessPath && auth.account?.role === 'STAFF'
    && (checking || accessError || staffBusinessAccessError || staffAccountLoadError)
  const managementStoreNotice = managementStore.pending
    ? <StatusMessage kind="loading">점포 정보를 확인하는 중입니다.</StatusMessage>
    : managementStore.retry && <div className="space-y-2">
      <StatusMessage error traceId={managementStore.error?.traceId}>점포 정보를 불러오지 못했습니다.</StatusMessage>
      <Button secondary onClick={() => { void managementStore.retry() }}>다시 확인</Button>
    </div>
  return (
    <AppLayout key={`${auth.generation ?? 'signed-out'}:${auth.status === 'anonymous' ? 'ended' : 'active'}`}
      account={hideStoreName ? { ...layoutAccount, staffContext: currentStaffAccount?.staffContext
        ? { ...currentStaffAccount.staffContext, storeName: null } : null } : layoutAccount}
      notificationsAvailable={auth.status === 'authenticated'}
      hideWorkMenu={managementStore.pending || (checking && Boolean(storeRoute || requestedManagementStoreId))}
      store={managementStore.store}
      path={path} storeId={storeRoute?.storeId} wide={Boolean(boardRoute) || Page === BillingPage || path === routes.stores || path === routes.staff || path === routes.suppliers}>
      {auth.notice && <StatusMessage error={['failed', 'expired'].includes(auth.notice.kind)}
        warning={auth.notice.kind === 'uncertain'} kind={auth.notice.kind === 'success' ? 'success' : 'info'} traceId={auth.notice.traceId}>
        {auth.notice.message}
      </StatusMessage>}
      {auth.status === 'social' ? <SocialAuthPanel auth={auth} /> : <>
        {checking && <>{!confirmedHandoverDenial && <StatusMessage>{isStoreBusinessPath && auth.account?.role === 'STAFF' ? '최신 이용권 및 점원 권한을 확인하는 중입니다.' : '계정 정보를 확인하는 중입니다.'}</StatusMessage>}<FormError error={auth.error} />
          {auth.error && <Button onClick={() => { void restoreSession().catch(() => {}) }}>다시 확인</Button>}</>}
        <div hidden={checking} inert={checking ? true : undefined}>
          {!checking && Page !== LoginPage && <FormError error={auth.error} />}
          {!checking && !accessError && staffAccountLoadError && <section className="space-y-3">
            <StatusMessage error>최신 계정 정보를 확인하지 못해 점포 접근 상태를 판단할 수 없습니다.</StatusMessage>
            <FormError error={staffAccountLoadError} />
            <Button onClick={() => setStaffAccountRetry(value => value + 1)}>다시 확인</Button>
          </section>}
          {!checking && (accessError || staffBusinessAccessError) && <AccessErrorPage error={accessError ?? staffBusinessAccessError} account={currentStaffAccount ?? auth.account} />}
          {!checking && !accessError && !staffBusinessAccessError && !staffAccountLoadError && <Page key={storeRoute?.screen === 'items' ? storeRoute.storeId : undefined}
            account={currentStaffAccount ?? auth.account} storeId={storeRoute?.storeId} screen={storeRoute?.screen}
            loginDraft={loginDraft} loginError={auth.error}
            managementStoreNotice={managementStoreNotice}
            boardRoute={boardRoute}
            invalidReturnPath={isInvalidBillingReturn}
            returnParams={returnMatch ? { provider: returnMatch[1], paymentId: returnMatch[2], outcome: 'result' } : null}
            onApiError={reportApiError} />}
        </div>
      </>}
    </AppLayout>
  )
}
