import { useEffect, useRef, useSyncExternalStore } from 'react'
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
import { StaffPasswordPage } from '../pages/account/StaffPasswordPage.jsx'
import { BillingPage } from '../pages/billing/BillingPage.jsx'
import { LoginPage } from '../pages/login/LoginPage.jsx'
import { SocialAuthPanel } from '../pages/login/SocialAuthPanel.jsx'
import { NotFoundPage } from '../pages/NotFoundPage.jsx'
import { SignupPage } from '../pages/signup/SignupPage.jsx'
import { StoresPage } from '../pages/stores/StoresPage.jsx'
import { StoreCreatePage } from '../pages/stores/StoreCreatePage.jsx'
import { StoreDashboardPage } from '../pages/stores/StoreDashboardPage.jsx'
import { StoreOnboardingGuidePage } from '../pages/stores/StoreOnboardingGuidePage.jsx'
import { StoreSettingsPage } from '../pages/stores/StoreSettingsPage.jsx'
import { StoreRouteFrame } from '../pages/stores/StoreRouteFrame.jsx'
import { getSelectedStoreId, markStoreSelected } from '../pages/stores/storeSelectionState.js'
import { hasSkippedStoreOnboarding, isStoreOnboardingPending } from '../pages/stores/storeOnboardingState.js'
import { routes } from './routes.js'
import { StaffPage } from '../pages/staff/StaffPage.jsx'

const pages = {
  '/': LoginPage,
  [routes.login]: LoginPage,
  [routes.signup]: SignupPage,
  [routes.account]: AccountPage,
  [routes.accountPassword]: StaffPasswordPage,
  [routes.stores]: StoresPage,
  [routes.newStore]: StoreCreatePage,
  [routes.billing]: BillingPage,
  [routes.staff]: StaffPage,
}
const storePages = { dashboard: StoreDashboardPage, onboarding: StoreOnboardingGuidePage, settings: StoreSettingsPage }

/** 현재 경로에 해당하는 페이지를 공통 레이아웃 안에 표시한다. */
export function App() {
  // 인증 확인 중 레이아웃이 재생성되어도 같은 로그인 시도의 입력만 메모리에 보존한다.
  const loginDraft = useRef()
  const auth = useSyncExternalStore(subscribeSession, getSessionSnapshot)
  const pathname = location.pathname
  const returnMatch = pathname.match(/^\/billing\/return\/(kakaopay|toss-pay)\/([1-9]\d*)\/result$/)
  const isBillingReturnPath = pathname === routes.billingReturn || pathname.startsWith(`${routes.billingReturn}/`)
  const isInvalidBillingReturn = isBillingReturnPath && !returnMatch
  const publicPage = ['/', routes.login, routes.signup].includes(pathname)
  const authenticatedLanding = auth.status === 'authenticated' && publicPage
  const loginStoreId = auth.account?.role === 'OWNER' ? auth.account.ownerContext?.activeStoreIds?.[0] : undefined
  const skippedOnboarding = loginStoreId != null
    && hasSkippedStoreOnboarding(auth.account.accountId, loginStoreId)
  const pendingOnboarding = loginStoreId != null
    && isStoreOnboardingPending(auth.account.accountId, loginStoreId)
  const requestedPath = auth.status === 'anonymous' && auth.generation && !publicPage ? routes.login
    : authenticatedLanding ? routes.accountHomePath(auth.account, { pending: pendingOnboarding, skipped: skippedOnboarding }) : pathname
  const requestedStoreRoute = routes.resolveStoreRoute(requestedPath)
  const authorizedPath = auth.status === 'authenticated' ? routes.ownerAccessPath(requestedPath, auth.account) : requestedPath
  const path = auth.status === 'authenticated' && auth.account?.role === 'OWNER'
    ? routes.storeAccessPath(authorizedPath, authenticatedLanding && requestedStoreRoute
      ? requestedStoreRoute.storeId : getSelectedStoreId(auth.account.accountId))
    : authorizedPath
  const storeRoute = routes.resolveStoreRoute(path)
  const protectedPath = path === routes.account || path === routes.accountPassword || path === routes.stores || path === routes.newStore
    || path === routes.staff || path === routes.billing || path === routes.billingReturn || path.startsWith(`${routes.billingReturn}/`) || Boolean(storeRoute)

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
    if (authenticatedLanding && auth.account?.role === 'OWNER' && requestedStoreRoute) {
      markStoreSelected(auth.account.accountId, requestedStoreRoute.storeId)
    }
  }, [auth.account?.accountId, authenticatedLanding, requestedStoreRoute?.storeId])

  const Page = isBillingReturnPath && path === pathname ? BillingPage
    : storeRoute ? storePages[storeRoute.screen] ?? NotFoundPage : pages[path] ?? NotFoundPage
  const checking = auth.status === 'checking' || (protectedPath && auth.status !== 'authenticated')
  if (storeRoute && !checking && auth.account?.role === 'OWNER') {
    return <StoreRouteFrame key={`${auth.account.accountId}:${storeRoute.storeId}`} account={auth.account}
      path={path} storeId={storeRoute.storeId} page={Page} notice={auth.notice} />
  }
  return (
    <AppLayout key={`${auth.generation ?? 'signed-out'}:${auth.status === 'anonymous' ? 'ended' : 'active'}`}
      account={auth.account} path={path} storeId={storeRoute?.storeId} wide={path === routes.stores || path === routes.staff}>
      {auth.notice && <StatusMessage error={auth.notice.kind === 'failed'}>{auth.notice.message}</StatusMessage>}
      {auth.status === 'social' ? <SocialAuthPanel auth={auth} /> : <>
        {checking && <><StatusMessage>계정 정보를 확인하는 중입니다.</StatusMessage><FormError error={auth.error} />
          {auth.error && <Button onClick={() => { void restoreSession().catch(() => {}) }}>다시 확인</Button>}</>}
        <div hidden={checking} inert={checking ? true : undefined}>
          {!checking && Page !== LoginPage && <FormError error={auth.error} />}
          {(!checking || auth.account) && <Page account={auth.account} storeId={storeRoute?.storeId} screen={storeRoute?.screen}
            loginDraft={loginDraft} loginError={auth.error}
            invalidReturnPath={isInvalidBillingReturn}
            returnParams={returnMatch ? { provider: returnMatch[1], paymentId: returnMatch[2], outcome: 'result' } : null} />}
        </div>
      </>}
    </AppLayout>
  )
}
