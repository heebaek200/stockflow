import { useEffect, useSyncExternalStore } from 'react'
import { getSessionSnapshot, restoreSession, subscribeSession } from '../auth/session.js'
import { AppLayout } from '../components/layout/AppLayout.jsx'
import { FormError } from '../components/forms/FormError.jsx'
import { StatusMessage } from '../components/ui/StatusMessage.jsx'
import { Button } from '../components/ui/Button.jsx'
import { AccountPage } from '../pages/account/AccountPage.jsx'
import { LoginPage } from '../pages/login/LoginPage.jsx'
import { SocialAuthPanel } from '../pages/login/SocialAuthPanel.jsx'
import { NotFoundPage } from '../pages/NotFoundPage.jsx'
import { SignupPage } from '../pages/signup/SignupPage.jsx'
import { routes } from './routes.js'
import { PaymentSmokeTest } from '../pages/billing/PaymentSmokeTest.jsx' /* 추가 */


const pages = {
  '/': LoginPage,
  '/billing-test': PaymentSmokeTest, /* 추가 */
  [routes.login]: LoginPage,
  [routes.signup]: SignupPage,
  [routes.account]: AccountPage,
}

/** 현재 경로에 해당하는 페이지를 공통 레이아웃 안에 표시한다. */
export function App() {
  const auth = useSyncExternalStore(subscribeSession, getSessionSnapshot)
  const publicPage = ['/', routes.login, routes.signup].includes(location.pathname)
  const path = auth.status === 'anonymous' && auth.generation && !publicPage ? routes.login
    : auth.status === 'authenticated' && publicPage ? routes.account : location.pathname
  useEffect(() => {
    if ((auth.status === 'checking' && !auth.error) || (auth.status !== 'social' && location.pathname === routes.account && !auth.generation)) {
      void restoreSession().catch(() => {})
    }
  }, [auth.generation, auth.recovery])
  useEffect(() => {
    if (location.pathname !== path) history.replaceState(null, '', path)
  }, [path])
  const Page = Object.hasOwn(pages, path) ? pages[path] : NotFoundPage
  const checking = auth.status === 'checking' || (path === routes.account && auth.status !== 'authenticated')
  // Remount the entire screen and layout only when the login changes, clearing all account-scoped state.
  return (
    <AppLayout key={`${auth.generation ?? 'signed-out'}:${auth.status === 'anonymous' ? 'ended' : 'active'}`}>
      {auth.notice && <StatusMessage error={auth.notice.kind === 'failed'}>{auth.notice.message}</StatusMessage>}
      {auth.status === 'social' ? <SocialAuthPanel auth={auth} /> : <>
      {checking ? <>
        <StatusMessage>계정 정보를 확인하는 중입니다.</StatusMessage>
        <FormError error={auth.error} />
        {auth.error && <Button onClick={() => { void restoreSession().catch(() => {}) }}>다시 확인</Button>}
      </> : null}
      <div hidden={checking} inert={checking ? true : undefined}>
        {!checking && <FormError error={auth.error} />}
        {(!checking || auth.account) && <Page account={auth.account} />}
      </div>
      </>}
    </AppLayout>
  )
}
