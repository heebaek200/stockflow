import { useCallback, useEffect, useState, useSyncExternalStore } from 'react'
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
import { BillingPage } from '../pages/billing/BillingPage.jsx'
import { LoginPage } from '../pages/login/LoginPage.jsx'
import { SocialAuthPanel } from '../pages/login/SocialAuthPanel.jsx'
import { NotFoundPage } from '../pages/NotFoundPage.jsx'
import { SignupPage } from '../pages/signup/SignupPage.jsx'
import { routes } from './routes.js'

const pages = {
  '/': LoginPage,
  [routes.login]: LoginPage,
  [routes.signup]: SignupPage,
  [routes.account]: AccountPage,
  [routes.billing]: BillingPage,
}

// 등록된 점포 업무 경로에 만료 점원이 직접 접근해도 404와 이용권 만료를 구분한다.
const staffBusinessPath = /^\/stores\/[1-9]\d*\/(dashboard|work|items|receipts|sales|issues|stocktakes)$/

/** 현재 경로에 해당하는 페이지를 공통 레이아웃 안에 표시한다. */
export function App() {
  const auth = useSyncExternalStore(subscribeSession, getSessionSnapshot)
  const pathname = location.pathname
  const [accessError, setAccessError] = useState(null)
  const [staffAccountCheck, setStaffAccountCheck] = useState(null)
  const [staffAccountRetry, setStaffAccountRetry] = useState(0)
  const returnMatch = pathname.match(
      /^\/billing\/return\/(kakaopay|toss-pay)\/([1-9]\d*)\/result$/,
  )
  const isBillingReturnPath =
      pathname === routes.billingReturn ||
      pathname.startsWith(`${routes.billingReturn}/`)
  const isInvalidBillingReturn = isBillingReturnPath && !returnMatch
  const isStoreBusinessPath = staffBusinessPath.test(pathname)
  const publicPage = ['/', routes.login, routes.signup].includes(pathname)
  const protectedPage =
      pathname === routes.account ||
      pathname === routes.billing ||
      isBillingReturnPath ||
      isStoreBusinessPath

  const staffRouteKey = `${auth.generation ?? ''}:${pathname}`

  const refreshStaffAccount = useCallback(async () => {
    const routeKey = staffRouteKey
    setStaffAccountCheck({ routeKey, status: 'loading', account: null, error: null })
    try {
      const currentAccount = await getCurrentAccount()
      if (
        location.pathname !== pathname ||
        getSessionSnapshot().generation !== auth.generation
      ) return null

      setStaffAccountCheck({ routeKey, status: 'loaded', account: currentAccount, error: null })
      return currentAccount
    } catch (error) {
      if (
        location.pathname === pathname &&
        getSessionSnapshot().generation === auth.generation
      ) {
        setStaffAccountCheck({ routeKey, status: 'failed', account: null, error })
      }
      throw error
    }
  }, [auth.generation, pathname, staffRouteKey])

  useEffect(() => {
    if (
      !isStoreBusinessPath ||
      auth.status !== 'authenticated' ||
      auth.account?.role !== 'STAFF'
    ) {
      setStaffAccountCheck(null)
      return
    }

    void refreshStaffAccount().catch((error) => {
      if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(error?.code)) {
        setAccessError(error)
      }
    })
  }, [
    auth.account?.role,
    auth.status,
    isStoreBusinessPath,
    refreshStaffAccount,
    staffAccountRetry,
  ])

  const reportApiError = useCallback((error) => {
    // JWT 갱신과 로그인 종료는 공통 session 모듈이 맡는다.
    if (error?.status === 401 || error?.code === 'UNAUTHENTICATED') return
    if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(error?.code)) {
      if (
        error.code === 'ACCESS_DENIED' &&
        isStoreBusinessPath &&
        auth.account?.role === 'STAFF'
      ) {
        // 점포 API의 ACCESS_DENIED만으로 이용권 만료와 권한 부족을 구분할 수 없어 최신 계정을 다시 조회한다.
        void refreshStaffAccount()
          .then((currentAccount) => {
            if (!currentAccount) return
            setAccessError(
              currentAccount.entitlementActive
                ? error
                : { code: 'ENTITLEMENT_REQUIRED' },
            )
          })
          .catch(() => setAccessError(error))
        return
      }
      setAccessError(error)
    }
  }, [auth.account?.role, isStoreBusinessPath, refreshStaffAccount])

  useEffect(() => {
    setAccessError(null)
  }, [pathname, auth.generation])

  const path =
      auth.status === 'anonymous' && auth.generation && !publicPage
          ? routes.login
          : auth.status === 'authenticated' && publicPage
              ? routes.account
              : pathname

  useEffect(() => {
    if (
        (auth.status === 'checking' && !auth.error) ||
        (protectedPage &&
            auth.status !== 'social' &&
            !auth.generation)
    ) {
      void restoreSession().catch(() => {})
    }
  }, [auth.generation, auth.recovery, auth.status, auth.error, protectedPage])

  useEffect(() => {
    if (location.pathname !== path) {
      history.replaceState(null, '', path)
    }
  }, [path])

  const Page = isBillingReturnPath
      ? BillingPage
      : Object.hasOwn(pages, path)
          ? pages[path]
          : NotFoundPage

  const checking =
      auth.status === 'checking' ||
      (protectedPage && auth.status !== 'authenticated') ||
      (isStoreBusinessPath &&
          auth.account?.role === 'STAFF' &&
          (staffAccountCheck?.routeKey !== staffRouteKey || staffAccountCheck.status === 'loading'))
  const currentStaffAccount = staffAccountCheck?.routeKey === staffRouteKey
      ? staffAccountCheck.account
      : null
  const staffAccountLoadError = staffAccountCheck?.routeKey === staffRouteKey &&
      staffAccountCheck.status === 'failed'
      ? staffAccountCheck.error
      : null
  const staffBusinessAccessError = (() => {
    if (!isStoreBusinessPath || auth.account?.role !== 'STAFF' || !currentStaffAccount) return null
    const routeStoreId = Number(pathname.match(staffBusinessPath)?.[1])
    if (
      currentStaffAccount.role !== 'STAFF' ||
      currentStaffAccount.staffContext?.storeId !== routeStoreId
    ) {
      return { code: 'ACCESS_DENIED' }
    }
    // 소속 점포가 확인되면 업무 기능 권한보다 이용권 만료 안내를 우선한다.
    if (currentStaffAccount.entitlementActive === false) {
      return { code: 'ENTITLEMENT_REQUIRED' }
    }
    if (pathname.endsWith('/dashboard') && !currentStaffAccount.staffContext?.canViewDashboard) {
      return { code: 'ACCESS_DENIED' }
    }
    return null
  })()

  const layoutAccount = currentStaffAccount ?? auth.account

  return (
      <AppLayout
          key={`${auth.generation ?? 'signed-out'}:${
              auth.status === 'anonymous' ? 'ended' : 'active'
          }`}
          account={auth.status === 'authenticated' ? layoutAccount : null}
      >
        {auth.notice && (
            <StatusMessage error={auth.notice.kind === 'failed'}>
              {auth.notice.message}
            </StatusMessage>
        )}

        {auth.status === 'social' ? (
            <SocialAuthPanel auth={auth} />
        ) : (
            <>
              {checking && (
                  <>
                    {auth.status === 'anonymous' ? (
                        <>
                          <StatusMessage error>로그인이 필요합니다.</StatusMessage>
                          <a className="text-[#204d35] underline" href={routes.login}>
                            로그인으로 이동
                          </a>
                        </>
                    ) : isStoreBusinessPath && auth.account?.role === 'STAFF' ? (
                        <StatusMessage>최신 이용권 및 점원 권한을 확인하는 중입니다.</StatusMessage>
                    ) : (
                        <>
                          <StatusMessage>계정 정보를 확인하는 중입니다.</StatusMessage>
                          <FormError error={auth.error} />
                          {auth.error && (
                              <Button
                                  onClick={() => {
                                    void restoreSession().catch(() => {})
                                  }}
                              >
                                다시 확인
                              </Button>
                          )}
                        </>
                    )}
                  </>
              )}

              <div hidden={checking} inert={checking ? true : undefined}>
                {!checking && <FormError error={auth.error} />}
                {!checking && !accessError && staffAccountLoadError && (
                    <section className="space-y-3">
                      <StatusMessage error>최신 계정 정보를 확인하지 못해 점포 접근 상태를 판단할 수 없습니다.</StatusMessage>
                      <FormError error={staffAccountLoadError} />
                      <Button onClick={() => setStaffAccountRetry((retry) => retry + 1)}>
                        다시 확인
                      </Button>
                    </section>
                )}
                {!checking && (accessError || staffBusinessAccessError) && (
                    <AccessErrorPage error={accessError ?? staffBusinessAccessError} account={layoutAccount} />
                )}
                {!checking && !staffAccountLoadError && !accessError && !staffBusinessAccessError && (
                    <Page
                        account={layoutAccount}
                        invalidReturnPath={isInvalidBillingReturn}
                        returnParams={
                          returnMatch
                              ? {
                                provider: returnMatch[1],
                                paymentId: returnMatch[2],
                                outcome: 'result',
                              }
                              : null
                        }
                        onApiError={reportApiError}
                    />
                )}
              </div>
            </>
        )}
      </AppLayout>
  )
}
