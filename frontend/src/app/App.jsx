import { AppLayout } from '../components/layout/AppLayout.jsx'
import { AccountPage } from '../pages/account/AccountPage.jsx'
import { LoginPage } from '../pages/login/LoginPage.jsx'
import { NotFoundPage } from '../pages/NotFoundPage.jsx'
import { SignupPage } from '../pages/signup/SignupPage.jsx'
import { routes } from './routes.js'

const pages = {
  '/': LoginPage,
  [routes.login]: LoginPage,
  [routes.signup]: SignupPage,
  [routes.account]: AccountPage,
}

/** 현재 경로에 해당하는 페이지를 공통 레이아웃 안에 표시한다. */
export function App() {
  const Page = Object.hasOwn(pages, location.pathname) ? pages[location.pathname] : NotFoundPage
  return <AppLayout><Page /></AppLayout>
}
