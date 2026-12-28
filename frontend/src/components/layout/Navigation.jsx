import { t } from '../../i18n/index.js'
import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { routes } from '../../app/routes.js'
import { Icon } from '../ui/Icon.jsx'

/** 로그인된 사용자는 기존 첫 화면 결정 절차에 따라 이동한다. */
export function Brand() {
  return <a href={routes.login} className="app-brand">
    <img src="/favicon.svg" width="30" height="30" alt="" /><span>StockFlow</span>
  </a>
}

/** 메뉴 한 곳에서만 링크와 현재 화면 표시를 그린다. */
export function NavigationLinks({ links, current }) {
  return links.map(({ href, label, icon }) =>
    <a key={href} href={href} aria-current={href === current ? 'page' : undefined}>
      {icon && <Icon name={icon} />}{label}
    </a>)
}

/** 고정 사이드바와 모바일 메뉴의 그룹 및 현재 점포 표기를 공유한다. */
export function Navigation({ navigation, onClose }) {
  const { groups, storeName, current, storeMenu } = navigation
  const label = storeMenu ? t("navigation.storeMenu") : t("navigation.fullMenu")
  const menu = useRef(null)
  useEffect(() => {
    // 모달을 열거나 데스크톱으로 전환해 목록 높이가 정해진 후에만 선택 위치를 맞춘다.
    const nav = menu.current
    function revealCurrent() {
      const item = nav.querySelector('[aria-current="page"]')
      if (!item || !nav.clientHeight) return
      const offset = item.offsetTop - nav.scrollTop
      if (offset < 0 || offset + item.offsetHeight > nav.clientHeight) {
        nav.scrollTop = item.offsetTop - nav.clientHeight / 2
      }
    }
    revealCurrent()
    if (!window.ResizeObserver) return
    const observer = new window.ResizeObserver(revealCurrent)
    observer.observe(nav)
    return () => observer.disconnect()
  }, [current, storeMenu])
  return <div className="app-rail">
    <div className="rail-head">
      {onClose && <button type="button" aria-label={t("navigation.closeMenu")} onClick={onClose}><Icon name="close" size={21} /></button>}
      <Brand />
    </div>
    <nav ref={menu} aria-label={onClose ? t("navigation.mobile") + " " + label : label} className="rail-links">
      {groups.map(group => <div key={group.title}>
        <p>{group.title}</p>
        <NavigationLinks links={group.links} current={current} />
      </div>)}
    </nav>
    {storeName && <div className="rail-store">
      <Icon name="store" size={16} /><span className="line-clamp-2" title={storeName}>{storeName}</span>
    </div>}
  </div>
}

/** 배경 조작을 막고 Esc·바깥 클릭·데스크톱 전환 시 메뉴를 닫는다. */
function NavigationDrawer({ navigation, onClose }) {
  const dialog = useRef(null)
  useLayoutEffect(() => {
    const element = dialog.current
    const desktop = window.matchMedia('(min-width: 64rem)')
    function closeOnDesktop() {
      if (desktop.matches) element.close()
    }
    element.showModal()
    desktop.addEventListener('change', closeOnDesktop)
    return () => {
      desktop.removeEventListener('change', closeOnDesktop)
      element.close()
    }
  }, [])
  return <dialog className="app-drawer" ref={dialog} aria-label={t("navigation.operationsMenu")}
    onClose={event => { if (!event.currentTarget.open) onClose() }}
    onClick={event => { if (event.target === event.currentTarget) dialog.current.close() }}>
    <Navigation navigation={navigation} onClose={() => dialog.current.close()} />
  </dialog>
}

/** 작은 화면에서는 같은 업무 메뉴를 헤더의 버튼으로 연다. */
export function MobileMenu({ navigation }) {
  const [open, setOpen] = useState(false)
  return <>
    <button type="button" className="header-icon lg:hidden" aria-haspopup="dialog" aria-expanded={open}
      aria-label={navigation.storeMenu ? t("navigation.openStoreMenu") : t("navigation.openFullMenu")} onClick={() => setOpen(true)}>
      <Icon name="menu" size={21} />
    </button>
    {open && <NavigationDrawer navigation={navigation} onClose={() => setOpen(false)} />}
  </>
}
