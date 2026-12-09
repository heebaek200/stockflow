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
import { routes } from './routes.js'

const pages = {
  '/': LoginPage,
  [routes.login]: LoginPage,
  [routes.signup]: SignupPage,
  [routes.account]: AccountPage,
  [routes.accountPassword]: StaffPasswordPage,
  [routes.billing]: BillingPage,
}

/** 현재 경로에 해당하는 페이지를 공통 레이아웃 안에 표시한다. */
export function App() {
  // 인증 확인 중 레이아웃이 재생성되어도 같은 로그인 시도의 입력만 메모리에 보존한다.
  const loginDraft = useRef()
  const auth = useSyncExternalStore(subscribeSession, getSessionSnapshot)
  const pathname = location.pathname
  const returnMatch = pathname.match(
      /^\/billing\/return\/(kakaopay|toss-pay)\/([1-9]\d*)\/result$/,
  )
  const isBillingReturnPath =
      pathname === routes.billingReturn ||
      pathname.startsWith(`${routes.billingReturn}/`)
  const isInvalidBillingReturn = isBillingReturnPath && !returnMatch
  const publicPage = ['/', routes.login, routes.signup].includes(pathname)
  const protectedPage =
      pathname === routes.account ||
      pathname === routes.accountPassword ||
      pathname === routes.billing ||
      isBillingReturnPath

  const path =
      auth.status === 'anonymous' && auth.generation && !publicPage
          ? routes.login
          : auth.status === 'authenticated' && publicPage
              ? routes.account
              : pathname

  useEffect(() => {
    if (auth.status === 'authenticated' || !publicPage) loginDraft.current = undefined
  }, [auth.status, publicPage])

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

  const Page = isBillingReturnPath && path === pathname
      ? BillingPage
      : Object.hasOwn(pages, path)
          ? pages[path]
          : NotFoundPage

  const checking =
      auth.status === 'checking' ||
      (protectedPage && path === pathname && auth.status !== 'authenticated')

  return (
      <AppLayout
          key={`${auth.generation ?? 'signed-out'}:${
              auth.status === 'anonymous' ? 'ended' : 'active'
          }`}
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
                {!checking && Page !== LoginPage && <FormError error={auth.error} />}
                {!checking && (
                    <Page
                        loginDraft={loginDraft}
                        loginError={auth.error}
                        account={auth.account}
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
                    />
                )}
              </div>
            </>
        )}
      </AppLayout>
  )
}
