import { currentLanguage } from "../../i18n/index.js"
import { localizedDateTimeFormat } from "../../i18n/format.js"
import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { useCallback, useEffect, useId, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { listNotifications, markAllNotificationsRead, markNotificationRead } from '../../api/notificationApi.js'
import { getStore } from '../../api/storeApi.js'
import { getItem } from '../../api/inventoryApi.js'
import { routes } from '../../app/routes.js'
import { AccessErrorNotice } from '../../pages/AccessErrorPage.jsx'
import { getSelectedStoreId, markStoreSelected } from '../../pages/stores/storeSelectionState.js'
import { Icon } from '../ui/Icon.jsx'
import { ItemGlyph } from '../../pages/items/ItemGlyph.jsx'
import { StatusMessage } from '../ui/StatusMessage.jsx'
import { Pagination } from '../ui/Pagination.jsx'
import { createPageRequest } from '../../async/createPageRequest.js'

const titles = catalog({
  STOCK_SHORTAGE: fixed("headernotifications.lowStock"),
  STOCK_EXCESS: fixed("headernotifications.excessStock"),
  ENTITLEMENT_EXPIRY: fixed("headernotifications.subscriptionExpiringSoon"),
})
const dateTime = localizedDateTimeFormat({
  dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Seoul',
})
const actionStyle = 'notification-action'

/** 헤더의 버튼 스타일로 알림 페이지를 이동한다. */
function NotificationPageButton({ children, disabled, onClick }) {
  return <button type="button" className={actionStyle} disabled={disabled} onClick={onClick}>{children}</button>
}
const titleStyle = 'notification-title'

function navigateTo(path) {
  window.location.assign(path)
}

function notificationTitle(type) {
  return Object.hasOwn(titles, type) ? titles[type] : t("headernotifications.notifications")
}

async function resolveName({ id, load }, signal) {
  const result = await load(signal).catch(() => null)
  return String(result?.id) === String(id) && typeof result.name === 'string' ? result.name.trim() : ''
}

/** 이름을 개별 응답 순서대로 표시하며 같은 페이지의 완료·진행 중 조회를 재사용한다. */
function useNotificationNames(data, currentStoreId) {
  const cache = useRef(null)
  const [result, setResult] = useState(null)
  const requests = useMemo(() => {
    if (!data) return null
    const requests = new Map()
    for (const { storeId, itemId } of data.items) {
      if (storeId == null) continue
      if (String(storeId) !== currentStoreId) {
        requests.set(`store:${storeId}`, { id: storeId, load: signal => getStore(storeId, { signal }) })
      }
      if (itemId != null) {
        requests.set(`item:${storeId}:${itemId}`, { id: itemId, load: signal => getItem(storeId, itemId, { signal }) })
      }
    }
    return { byKey: requests, scope: `${data.page}:${[...requests.keys()].sort().join(',')}` }
  }, [data, currentStoreId])

  useEffect(() => () => { cache.current = null }, [])

  useEffect(() => {
    if (!requests) return
    const controller = new AbortController()
    if (cache.current?.scope !== requests.scope) {
      cache.current = { scope: requests.scope, names: new Map(), pending: new Set() }
    }
    const current = cache.current
    const publish = () => setResult({ scope: current.scope, names: new Map(current.names) })

    for (const [key, request] of requests.byKey) {
      if (current.names.get(key) || current.pending.has(key)) continue
      current.names.delete(key)
      current.pending.add(key)
      void resolveName(request, controller.signal).then(name => {
        if (cache.current !== current) return
        current.pending.delete(key)
        current.names.set(key, name)
        publish()
      })
    }
    publish()
    return () => controller.abort()
  }, [requests])

  return result?.scope === requests?.scope ? result?.names : undefined
}

function displayName(names, key, label) {
  const name = names?.get(key)
  if (name === undefined) return t("headernotifications.checkingName", { v0: label })
  return name || t("headernotifications.unableToVerifyName", { v0: label })
}

/** 재고 알림은 대상 점포를 검증한 뒤 이동하고 이용권 알림은 결제 화면으로 연결한다. */
function NotificationTitle({ item, disabled, onOpenStore }) {
  const title = notificationTitle(item.type)
  if (item.type === 'ENTITLEMENT_EXPIRY') return <a className={titleStyle} href={routes.billing}>{title}</a>
  if ((item.type === 'STOCK_SHORTAGE' || item.type === 'STOCK_EXCESS') && /^[1-9]\d*$/.test(String(item.storeId))) {
    return <button type="button" className={titleStyle} disabled={disabled} onClick={() => onOpenStore(String(item.storeId))}>{title}</button>
  }
  return <p className="font-semibold">{title}</p>
}

/** 품목명은 조회가 끝난 항목부터 아이콘에 반영하고 읽음 상태와 점포 이동을 분리한다. */
function NotificationRow({ item, names, store, currentStoreId, busy, openStore, markRead }) {
  const unread = item.readAt == null
  const itemKey = `item:${item.storeId}:${item.itemId}`
  const storeName = item.storeId == null ? t("headernotifications.allStores") : String(item.storeId) === currentStoreId
    ? store.name : displayName(names, `store:${item.storeId}`, t("headernotifications.store"))
  return <li className="notification-row" data-unread={unread} data-type={item.type}>
    {item.itemId != null ? <ItemGlyph name={names?.get(itemKey)} />
      : <span className="item-glyph"><Icon name={item.type === 'ENTITLEMENT_EXPIRY' ? 'wallet' : 'bell'} size={16} /></span>}
    <div className="min-w-0">
      <NotificationTitle item={item} disabled={busy} onOpenStore={openStore} />
      <p>{storeName}{item.itemId != null && ` · ${displayName(names, itemKey, t("headernotifications.item"))}`}</p>
      <time dateTime={item.notifiedAt}>{dateTime.format(new Date(item.notifiedAt))}</time>
    </div>
    {unread ? <button type="button" className={actionStyle} disabled={busy}
      aria-label={notificationTitle(item.type) + " " + t("headernotifications.markAsRead")} onClick={() => void markRead(() => markNotificationRead(item.id))}>
      <Icon name="check" size={14} />{t("headernotifications.markAsRead")}</button> : <span className="notification-read"><Icon name="check" size={14} />{t("headernotifications.read")}</span>}
  </li>
}

/** 점주 알림의 배지와 현재 페이지를 헤더에서 관리한다. */
export function HeaderNotifications({ account, store, navigate = navigateTo }) {
  const panelId = useId()
  const container = useRef(null)
  const trigger = useRef(null)
  const pending = useRef(null)
  const pageRequest = useMemo(() => createPageRequest(listNotifications), [account.accountId])
  const view = useSyncExternalStore(pageRequest.subscribe, pageRequest.getSnapshot, pageRequest.getSnapshot)
  const navigationController = useRef(null)
  const [open, setOpen] = useState(false)
  const [unreadCount, setUnreadCount] = useState(null)
  const [requestedPage, setRequestedPage] = useState(0)
  const [busy, setBusy] = useState(false)
  const [writeError, setWriteError] = useState('')
  const [navigationError, setNavigationError] = useState(null)
  const currentStoreId = store?.name ? String(store.id) : undefined
  const names = useNotificationNames(open ? view.data : undefined, currentStoreId)

  /** 패널을 닫을 때 진행 중인 점포 이동의 응답을 무시하도록 한다. */
  const closePanel = useCallback(() => {
    if (pending.current?.kind === 'storeNavigation') {
      navigationController.current?.abort()
      navigationController.current = null
      pending.current = null
      setBusy(false)
    }
    setOpen(false)
  }, [])

  const loadPage = useCallback(async page => {
    const operation = Symbol()
    pending.current = operation
    setRequestedPage(page)
    setWriteError('')
    setNavigationError(null)
    try {
      const result = await pageRequest.load({ page })
      if (pending.current === operation && result?.data) setUnreadCount(result.data.unreadCount)
    } finally {
      if (pending.current === operation) pending.current = null
    }
  }, [pageRequest])

  useEffect(() => {
    void loadPage(0)
    return () => {
      pageRequest.cancel()
      navigationController.current?.abort()
      navigationController.current = null
      pending.current = null
    }
  }, [loadPage, pageRequest])

  useEffect(() => {
    if (!open) return
    // 모드만 바꿀 때는 확인 중인 알림 페이지와 스크롤을 유지한다.
    const modes = container.current?.closest('.app-header')?.querySelector('.theme-toggle')
    function dismissOutside(event) {
      if (!container.current?.contains(event.target) && !modes?.contains(event.target)) closePanel()
    }
    function dismissOnEscape(event) {
      if (event.key !== 'Escape' || event.defaultPrevented) return
      closePanel()
      if (container.current?.contains(document.activeElement)) trigger.current?.focus()
    }
    document.addEventListener('pointerdown', dismissOutside)
    document.addEventListener('focusin', dismissOutside)
    document.addEventListener('keydown', dismissOnEscape)
    return () => {
      document.removeEventListener('pointerdown', dismissOutside)
      document.removeEventListener('focusin', dismissOutside)
      document.removeEventListener('keydown', dismissOnEscape)
    }
  }, [open, closePanel])

  async function markRead(saveRead) {
    if (pending.current || !view.data) return
    const operation = Symbol()
    pending.current = operation
    setBusy(true)
    setWriteError('')
    setNavigationError(null)
    try {
      const result = await saveRead()
      if (pending.current !== operation) return
      setUnreadCount(result.unreadCount)
      setBusy(false)
      void loadPage(view.data.page)
    } catch {
      if (pending.current !== operation) return
      pending.current = null
      setBusy(false)
      setWriteError(t("headernotifications.unableToMarkTheNotificationAsReadPleaseTry"))
    }
  }

  async function openStore(storeId) {
    if (pending.current) return
    const operation = { kind: 'storeNavigation' }
    const controller = new AbortController()
    navigationController.current = controller
    pending.current = operation
    setBusy(true)
    setNavigationError(null)
    setWriteError('')
    try {
      const target = await getStore(storeId, { signal: controller.signal })
      if (pending.current !== operation || controller.signal.aborted) return
      if (String(target?.id) !== storeId) throw new Error(t("headernotifications.unableToVerifyTheDestinationStore"))
      const previousStoreId = getSelectedStoreId(account.accountId)
      markStoreSelected(account.accountId, storeId)
      if (getSelectedStoreId(account.accountId) !== storeId) throw new Error(t("headernotifications.unableToSaveTheStoreSelection"))
      try {
        navigate(routes.storeItems(storeId))
      } catch (error) {
        if (getSelectedStoreId(account.accountId) === storeId) markStoreSelected(account.accountId, previousStoreId)
        throw error
      }
    } catch (error) {
      if (pending.current === operation && !controller.signal.aborted) setNavigationError(error)
    } finally {
      if (navigationController.current === controller) navigationController.current = null
      if (pending.current === operation) {
        pending.current = null
        setBusy(false)
      }
    }
  }

  function changePage(page) {
    if (!pending.current) void loadPage(page)
  }

  const countLabel = unreadCount == null ? '' : BigInt(unreadCount).toLocaleString(currentLanguage())
  const hasUnread = unreadCount != null && BigInt(unreadCount) > 0n
  const { data, status } = view
  const countDescription = status === 'error' ? t("headernotifications.lastConfirmedUnread") : t("headernotifications.unread")

  return (
    <div ref={container} className="relative">
      <button ref={trigger} type="button" aria-label={countLabel ? t("headernotifications.notificationsItems", { v0: countDescription, v1: countLabel }) : t("headernotifications.notifications")}
        aria-expanded={open} aria-controls={panelId}
        className="header-icon relative"
        onClick={() => {
          if (open) return closePanel()
          if (data) changePage(0)
          setOpen(true)
        }}>
        <Icon name="bell" size={20} />
        {hasUnread && <span aria-hidden="true" className="notification-count">{BigInt(unreadCount) > 99n ? '99+' : countLabel}</span>}
      </button>
      <section id={panelId} hidden={!open} aria-labelledby={`${panelId}-title`}
        className="notification-panel">
        {open && <>
          <div className="notification-heading">
            <h2 id={`${panelId}-title`} className="text-base font-bold">{t("headernotifications.notifications")}</h2>
            {countLabel && <span className="notification-unread">{countDescription} {countLabel}{t("headernotifications.items")}</span>}
            <button type="button" className={actionStyle} disabled={!data || busy || !hasUnread}
              onClick={() => void markRead(markAllNotificationsRead)}><Icon name="check" size={15} />{t("headernotifications.markAllAsRead")}</button>
            <button type="button" className="header-icon" aria-label={t("headernotifications.closeNotifications")}
              onClick={() => { closePanel(); trigger.current?.focus() }}><Icon name="close" size={16} /></button>
          </div>
          <StatusMessage error>{writeError}</StatusMessage>
          {navigationError && <AccessErrorNotice error={navigationError} account={account} />}
          {status === 'loading' && <StatusMessage kind="loading">{t("headernotifications.loadingNotifications")}</StatusMessage>}
          {status === 'error' && <>
            <StatusMessage error>{t("headernotifications.unableToLoadNotifications")}</StatusMessage>
            <button type="button" className={actionStyle} onClick={() => changePage(requestedPage)}>{t("headernotifications.tryAgain")}</button>
          </>}
          {data && (data.items.length === 0
            ? <StatusMessage kind="empty">{t("headernotifications.noNotificationsToDisplay")}</StatusMessage>
            : <ul aria-label={t("headernotifications.notificationList")} className="notification-list">
              {data.items.map(item => <NotificationRow key={item.id} item={item} store={store} names={names}
                currentStoreId={currentStoreId} busy={busy} openStore={openStore} markRead={markRead} />)}
            </ul>)}
          {data && <Pagination result={data} label={t("headernotifications.notificationPage")} className="notification-pages"
            container="div" control={NotificationPageButton} disabled={busy} onPage={changePage}
            renderPage={({ page }) => <span>{(page + 1).toLocaleString(currentLanguage())}{" " + t("headernotifications.page")}</span>} />}
        </>}
      </section>
    </div>
  )
}
