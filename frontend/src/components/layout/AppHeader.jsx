import { useEffect, useRef } from 'react'
import { signOut } from '../../auth/session.js'
import { routes } from '../../app/routes.js'
import { FormError } from '../forms/FormError.jsx'
import { Icon } from '../ui/Icon.jsx'
import { ThemeToggle } from '../ui/ThemeToggle.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { HeaderNotifications } from './HeaderNotifications.jsx'
import { Brand, MobileMenu, NavigationLinks } from './Navigation.jsx'

/** 점주는 기존 점포 선택 흐름으로 이동하며 점원에게는 확인된 점포명만 표시한다. */
function Location({ navigation, owner }) {
  const { storeName, active } = navigation
  if (!storeName && !active) return <span className="truncate font-semibold">StockFlow</span>
  if (!storeName) return <span className="flex min-w-0 items-center gap-2 font-semibold">
    <Icon name={active.icon} /><span className="truncate">{active.label}</span>
  </span>

  const name = <><Icon name="store" /><span>{storeName}</span></>
  return <div className="flex min-w-0 items-center gap-3">
    {owner ? <a className="header-store" href={routes.stores} title={storeName}
      aria-label={`${storeName}, 점포 전환`}>{name}<Icon name="down" size={14} /></a>
      : <span className="header-store" title={storeName}>{name}</span>}
    {active && <span className="hidden shrink-0 items-center gap-2 text-sm text-muted md:flex">
      <Icon name="right" size={14} />{active.label}
    </span>}
  </div>
}

/** 계정 링크는 기본 키보드 탐색을 사용하고 포커스가 영역을 벗어나면 닫는다. */
function AccountMenu({ account, navigation }) {
  const menu = useRef(null)
  const logout = useRequestState()
  const owner = account.role === 'OWNER'
  const role = owner ? '점주' : '점원'
  const name = account.displayName?.trim() || role
  useEffect(() => {
    const details = menu.current
    function closeOutside(event) {
      if (!details.contains(event.target)) details.open = false
    }
    document.addEventListener('pointerdown', closeOutside)
    return () => document.removeEventListener('pointerdown', closeOutside)
  }, [])

  function closeOnEscape(event) {
    if (event.key !== 'Escape' || !menu.current.open) return
    event.preventDefault()
    menu.current.open = false
    menu.current.querySelector('summary').focus()
  }

  return <details className="account-menu" ref={menu} onKeyDown={closeOnEscape}
    onBlur={event => {
      if (event.relatedTarget && !menu.current.contains(event.relatedTarget)) menu.current.open = false
    }}>
    <summary aria-label="계정 메뉴" title={name + ' · ' + role}>
      <span className="account-avatar">{Array.from(name)[0]}</span>
      <span className="hidden max-w-32 truncate font-semibold md:block">{name}</span>
      <span className="hidden text-xs text-muted md:block">{role}</span>
      <span className="hidden md:block"><Icon name="down" size={14} /></span>
    </summary>
    <nav aria-label="계정 메뉴" className="account-panel">
      <div className="mb-1 border-b border-line p-3 [overflow-wrap:anywhere]">
        <strong>{name}</strong><span className="ml-2 text-xs text-muted">{role}</span>
      </div>
      <NavigationLinks links={navigation.links} current={navigation.current} />
      {owner && <div className="mt-1 border-t border-line pt-1">
        <button type="button" className="account-logout" aria-disabled={logout.pending}
          onClick={() => void logout.run(signOut)}>
          {logout.pending ? '로그아웃 중…' : '로그아웃'}
        </button>
        <FormError error={logout.error} />
      </div>}
    </nav>
  </details>
}

/** 점포·업무 위치와 계정 동작을 한 줄에 유지한다. 공개 화면은 로그인과 가입을 바로 제공한다. */
export function AppHeader({ account, navigation, notificationsAvailable, store }) {
  const owner = account?.role === 'OWNER'
  return <header className="app-header">
    {navigation.groups.length ? <>
      <MobileMenu navigation={navigation} />
      <Location navigation={navigation} owner={owner} />
    </> : <Brand />}
    <div className="ml-auto flex shrink-0 items-center gap-1 sm:gap-3">
      <ThemeToggle />
      {notificationsAvailable && owner && <HeaderNotifications key={account.accountId} account={account} store={store} />}
      {account ? <AccountMenu key={`account-${account.accountId}`} account={account} navigation={navigation} />
        : <nav aria-label="계정 메뉴" className="public-links">
          <NavigationLinks links={navigation.links} current={navigation.current} />
        </nav>}
    </div>
  </header>
}
