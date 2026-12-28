import { t } from '../../i18n/index.js'
import { AppHeader } from './AppHeader.jsx'
import { Navigation } from './Navigation.jsx'
import { layoutNavigation } from './layoutNavigation.js'

/** 기존 경로에서 전달한 계정·점포 정보로 탐색 영역을 구성하고 업무 본문은 유지한다. */
export function AppLayout({ children, account, path, wide = false, store, storeId, notificationsAvailable = true }) {
  const navigation = layoutNavigation({ account, path, store, storeId })
  const fullWidth = wide || navigation.storeMenu
  return <div className={navigation.groups.length ? 'app-shell with-navigation' : 'app-shell'}>
    <a href="#main-content" className="skip-content">{t("applayout.skipToMainContent")}</a>
    {navigation.groups.length > 0 && <aside className="sticky top-0 hidden h-dvh lg:block">
      <Navigation navigation={navigation} />
    </aside>}
    <div className="min-w-0">
      <AppHeader account={account} navigation={navigation} store={store} notificationsAvailable={notificationsAvailable} />
      <main id="main-content" tabIndex={-1} className={`app-content ${fullWidth ? 'max-w-[96rem]' : 'max-w-xl'}`}>
        {children}
      </main>
    </div>
  </div>
}
