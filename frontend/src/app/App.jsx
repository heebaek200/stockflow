import {useCallback, useEffect, useRef, useState, useSyncExternalStore} from 'react'
import {
    getSessionSnapshot,
    restoreSession,
    subscribeSession,
} from '../auth/session.js'
import {AppLayout} from '../components/layout/AppLayout.jsx'
import {FormError} from '../components/forms/FormError.jsx'
import {StatusMessage} from '../components/ui/StatusMessage.jsx'
import {Button} from '../components/ui/Button.jsx'
import {AccountPage} from '../pages/account/AccountPage.jsx'
import {getCurrentAccount} from '../api/accountApi.js'
import {AccessErrorPage} from '../pages/AccessErrorPage.jsx'
import {StaffPasswordPage} from '../pages/account/StaffPasswordPage.jsx'
import {BillingPage} from '../pages/billing/BillingPage.jsx'
import {LoginPage} from '../pages/login/LoginPage.jsx'
import {SocialAuthPanel} from '../pages/login/SocialAuthPanel.jsx'
import {NotFoundPage} from '../pages/NotFoundPage.jsx'
import {SignupPage} from '../pages/signup/SignupPage.jsx'
import {StoresPage} from '../pages/stores/StoresPage.jsx'
import {StoreCreatePage} from '../pages/stores/StoreCreatePage.jsx'
import {StoreDashboardPage} from '../pages/stores/StoreDashboardPage.jsx'
import {StoreOnboardingGuidePage} from '../pages/stores/StoreOnboardingGuidePage.jsx'
import {StoreSettingsPage} from '../pages/stores/StoreSettingsPage.jsx'
import {StoreRouteFrame} from '../pages/stores/StoreRouteFrame.jsx'
import {getSelectedStoreId, markStoreSelected} from '../pages/stores/storeSelectionState.js'
import {hasSkippedStoreOnboarding, isStoreOnboardingPending} from '../pages/stores/storeOnboardingState.js'
import {routes} from './routes.js'
import {StaffPage} from '../pages/staff/StaffPage.jsx'
import {ItemsPage} from '../pages/items/ItemsPage.jsx'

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
const storePages = {dashboard: StoreDashboardPage, onboarding: StoreOnboardingGuidePage, settings: StoreSettingsPage, items: ItemsPage}
const staffBusinessPath = /^\/stores\/([1-9]\d*)\/(dashboard|onboarding|work|items|receipts|sales|issues|stocktakes|orders|recommendations|settings)$/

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
        : authenticatedLanding ? routes.accountHomePath(auth.account, {
            pending: pendingOnboarding,
            skipped: skippedOnboarding
        }) : pathname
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
    const isStoreBusinessPath = staffBusinessPath.test(path)
    const protectedPath = path === routes.account || path === routes.accountPassword || path === routes.stores || path === routes.newStore
        || path === routes.staff || path === routes.billing || path === routes.billingReturn || path.startsWith(`${routes.billingReturn}/`) || Boolean(storeRoute)

    const staffRouteKey = `${auth.generation ?? ''}:${path}`
    const refreshStaffAccount = useCallback(async () => {
        const routeKey = staffRouteKey
        setStaffAccountCheck({routeKey, status: 'loading', account: null, error: null})
        try {
            const currentAccount = await getCurrentAccount()
            if (location.pathname !== path || getSessionSnapshot().generation !== auth.generation) return null
            setStaffAccountCheck({routeKey, status: 'loaded', account: currentAccount, error: null})
            return currentAccount
        } catch (error) {
            if (location.pathname === path && getSessionSnapshot().generation === auth.generation) {
                setStaffAccountCheck({routeKey, status: 'failed', account: null, error})
            }
            throw error
        }
    }, [auth.generation, path, staffRouteKey])

    useEffect(() => {
        if (!isStoreBusinessPath || auth.status !== 'authenticated' || auth.account?.role !== 'STAFF') {
            setStaffAccountCheck(null)
            return
        }
        void refreshStaffAccount().catch(error => {
            if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(error?.code)) setAccessError(error)
        })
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
            return {code: 'ACCESS_DENIED'}
        }
        // 소속 점원은 기능별 권한보다 이용권 만료 안내를 먼저 받는다.
        if (currentStaffAccount.entitlementActive === false) return {code: 'ENTITLEMENT_REQUIRED'}
        if (path.endsWith('/dashboard') && !currentStaffAccount.staffContext?.canViewDashboard) return {code: 'ACCESS_DENIED'}
        // 소속 점원은 품목을 조회할 수 있다. 대시보드 접근에는 별도 권한이 필요하다.
        if (!['dashboard', 'items'].includes(match?.[2])) return {code: 'ACCESS_DENIED'}
        return null
    })()

    const reportApiError = useCallback(error => {
        if (error?.status === 401 || error?.code === 'UNAUTHENTICATED') return
        if (!['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(error?.code)) return
        if (error.code === 'ACCESS_DENIED' && isStoreBusinessPath && auth.account?.role === 'STAFF') {
            void refreshStaffAccount().then(current => {
                if (current) setAccessError(current.entitlementActive ? error : {code: 'ENTITLEMENT_REQUIRED'})
            }).catch(() => setAccessError(error))
            return
        }
        setAccessError(error)
    }, [auth.account?.role, isStoreBusinessPath, refreshStaffAccount])

    useEffect(() => {
        setAccessError(null)
    }, [path, auth.generation])

    useEffect(() => {
        if (auth.status === 'authenticated' || !publicPage) loginDraft.current = undefined
    }, [auth.status, publicPage])

    useEffect(() => {
        if ((auth.status === 'checking' && !auth.error)
            || (protectedPath && auth.status === 'anonymous' && !auth.generation)
            || (auth.status !== 'social' && location.pathname === routes.account && !auth.generation)) {
            void restoreSession().catch(() => {
            })
        }
    }, [auth.error, auth.generation, auth.recovery, auth.status, protectedPath])
    useEffect(() => {
        if (location.pathname !== path) history.replaceState(null, '', path)
    }, [path])
    useEffect(() => {
        if (authenticatedLanding && auth.account?.role === 'OWNER' && requestedStoreRoute) {
            markStoreSelected(auth.account.accountId, requestedStoreRoute.storeId)
        }
    }, [auth.account?.accountId, authenticatedLanding, requestedStoreRoute?.storeId])

    const Page = isBillingReturnPath && path === pathname ? BillingPage
        : storeRoute ? storePages[storeRoute.screen] ?? NotFoundPage : pages[path] ?? NotFoundPage
    const checking = auth.status === 'checking' || (protectedPath && auth.status !== 'authenticated')
        || (isStoreBusinessPath && auth.account?.role === 'STAFF'
            && (staffAccountCheck?.routeKey !== staffRouteKey || staffAccountCheck.status === 'loading'))
    if (storeRoute && !checking && auth.account?.role === 'OWNER') {
        return <StoreRouteFrame key={`${auth.account.accountId}:${storeRoute.storeId}`} account={auth.account}
                                path={path} storeId={storeRoute.storeId} page={Page} notice={auth.notice}/>
    }
    return (
        <AppLayout key={`${auth.generation ?? 'signed-out'}:${auth.status === 'anonymous' ? 'ended' : 'active'}`}
                   account={currentStaffAccount ?? auth.account} path={path} storeId={storeRoute?.storeId}
                   wide={path === routes.stores || path === routes.staff}>
            {auth.notice && <StatusMessage error={auth.notice.kind === 'failed'}>{auth.notice.message}</StatusMessage>}
            {auth.status === 'social' ? <SocialAuthPanel auth={auth}/> : <>
            {checking && <>
                <StatusMessage>{isStoreBusinessPath && auth.account?.role === 'STAFF' ? '최신 이용권 및 점원 권한을 확인하는 중입니다.' : '계정 정보를 확인하는 중입니다.'}</StatusMessage><FormError
                error={auth.error}/>
                {auth.error && <Button onClick={() => {
                    void restoreSession().catch(() => {
                    })
                }}>다시 확인</Button>}</>}
            <div hidden={checking} inert={checking ? true : undefined}>
                {!checking && Page !== LoginPage && <FormError error={auth.error}/>}
                {!checking && !accessError && staffAccountLoadError && <section className="space-y-3">
                    <StatusMessage error>최신 계정 정보를 확인하지 못해 점포 접근 상태를 판단할 수 없습니다.</StatusMessage>
                    <FormError error={staffAccountLoadError}/>
                    <Button onClick={() => setStaffAccountRetry(value => value + 1)}>다시 확인</Button>
                </section>}
                {!checking && (accessError || staffBusinessAccessError) &&
                    <AccessErrorPage error={accessError ?? staffBusinessAccessError}
                                     account={currentStaffAccount ?? auth.account}/>}
                {!checking && !accessError && !staffBusinessAccessError && !staffAccountLoadError &&
                  <Page key={storeRoute?.screen === 'items' ? storeRoute.storeId : undefined}
                  account={currentStaffAccount ?? auth.account}
                 storeId={storeRoute?.storeId} screen={storeRoute?.screen}
                 loginDraft={loginDraft} loginError={auth.error}
                 invalidReturnPath={isInvalidBillingReturn}
                 returnParams={returnMatch ? {
                     provider: returnMatch[1],
                     paymentId: returnMatch[2],
                     outcome: 'result'
                 } : null}
                 onApiError={reportApiError}/>
            }
            </div>
                </>}
        </AppLayout>
    )
}
