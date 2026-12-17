import { useCallback, useEffect, useId, useMemo, useRef, useState } from 'react'
import { listNotifications, markAllNotificationsRead, markNotificationRead } from '../../api/notificationApi.js'
import { getStore } from '../../api/storeApi.js'
import { getItem } from '../../api/inventoryApi.js'
import { routes } from '../../app/routes.js'
import { AccessErrorNotice } from '../../pages/AccessErrorPage.jsx'
import { getSelectedStoreId, markStoreSelected } from '../../pages/stores/storeSelectionState.js'
import { StatusMessage } from '../ui/StatusMessage.jsx'

const titles = {
  STOCK_SHORTAGE: '재고 부족',
  STOCK_EXCESS: '재고 과잉',
  ENTITLEMENT_EXPIRY: '이용권 만료 예정',
}
const dateTime = new Intl.DateTimeFormat('ko-KR', {
  dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Seoul',
})
const actionStyle = 'rounded-md px-2 py-1 text-sm font-semibold text-[#204d35] hover:bg-[#e8f2e8] disabled:opacity-50'
const titleStyle = 'text-left font-semibold text-[#204d35] underline underline-offset-2 disabled:opacity-50'

function navigateTo(path) {
  window.location.assign(path)
}

function notificationTitle(type) {
  return Object.hasOwn(titles, type) ? titles[type] : '알림'
}

async function resolveName({ id, load }) {
  const result = await load().catch(() => null)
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
        requests.set(`store:${storeId}`, { id: storeId, load: () => getStore(storeId) })
      }
      if (itemId != null) {
        requests.set(`item:${storeId}:${itemId}`, { id: itemId, load: () => getItem(storeId, itemId) })
      }
    }
    return { byKey: requests, scope: `${data.page}:${[...requests.keys()].sort().join(',')}` }
  }, [data, currentStoreId])

  useEffect(() => () => { cache.current = null }, [])

  useEffect(() => {
    if (!requests) return
    if (cache.current?.scope !== requests.scope) {
      cache.current = { scope: requests.scope, names: new Map(), pending: new Set() }
    }
    const current = cache.current
    const publish = () => setResult({ scope: current.scope, names: new Map(current.names) })

    for (const [key, request] of requests.byKey) {
      if (current.names.get(key) || current.pending.has(key)) continue
      current.names.delete(key)
      current.pending.add(key)
      void resolveName(request).then(name => {
        if (cache.current !== current) return
        current.pending.delete(key)
        current.names.set(key, name)
        publish()
      })
    }
    publish()
  }, [requests])

  return result?.scope === requests?.scope ? result?.names : undefined
}

function displayName(names, key, label) {
  const name = names?.get(key)
  if (name === undefined) return `${label} 이름 확인 중`
  return name || `${label} 이름 확인 불가`
}

function NotificationTitle({ item, disabled, onOpenStore }) {
  const title = notificationTitle(item.type)
  if (item.type === 'ENTITLEMENT_EXPIRY') return <a className={titleStyle} href={routes.billing}>{title}</a>
  if ((item.type === 'STOCK_SHORTAGE' || item.type === 'STOCK_EXCESS') && /^[1-9]\d*$/.test(String(item.storeId))) {
    return <button type="button" className={titleStyle} disabled={disabled} onClick={() => onOpenStore(String(item.storeId))}>{title}</button>
  }
  return <p className="font-semibold">{title}</p>
}

/** 점주 알림의 배지와 현재 페이지를 헤더에서 관리한다. */
export function HeaderNotifications({ account, store, navigate = navigateTo }) {
  const panelId = useId()
  const container = useRef(null)
  const trigger = useRef(null)
  const pending = useRef(null)
  const [open, setOpen] = useState(false)
  const [unreadCount, setUnreadCount] = useState(null)
  const [view, setView] = useState({ status: 'loading', page: 0n })
  const [busy, setBusy] = useState(false)
  const [writeError, setWriteError] = useState('')
  const [navigationError, setNavigationError] = useState(null)
  const currentStoreId = store?.name ? String(store.id) : undefined
  const names = useNotificationNames(open ? view.data : undefined, currentStoreId)

  /** 패널을 닫을 때 진행 중인 점포 이동의 응답을 무시하도록 한다. */
  const closePanel = useCallback(() => {
    if (pending.current?.kind === 'storeNavigation') {
      pending.current = null
      setBusy(false)
    }
    setOpen(false)
  }, [])

  const loadPage = useCallback(async page => {
    const operation = Symbol()
    pending.current = operation
    setView({ status: 'loading', page })
    setWriteError('')
    setNavigationError(null)
    try {
      const data = await listNotifications({ page })
      if (pending.current !== operation) return
      setView({ status: 'ready', page: BigInt(data.page), data })
      setUnreadCount(data.unreadCount)
    } catch {
      if (pending.current === operation) setView({ status: 'failed', page })
    } finally {
      if (pending.current === operation) pending.current = null
    }
  }, [])

  useEffect(() => {
    void loadPage(0n)
    return () => { pending.current = null }
  }, [loadPage])

  useEffect(() => {
    if (!open) return
    function dismissOnOutsideClick(event) {
      if (!container.current?.contains(event.target)) closePanel()
    }
    function dismissOnEscape(event) {
      if (event.key !== 'Escape' || event.defaultPrevented) return
      closePanel()
      if (container.current?.contains(document.activeElement)) trigger.current?.focus()
    }
    document.addEventListener('pointerdown', dismissOnOutsideClick)
    document.addEventListener('keydown', dismissOnEscape)
    return () => {
      document.removeEventListener('pointerdown', dismissOnOutsideClick)
      document.removeEventListener('keydown', dismissOnEscape)
    }
  }, [open, closePanel])

  async function markRead(saveRead) {
    if (pending.current || view.status !== 'ready') return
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
      void loadPage(view.page)
    } catch {
      if (pending.current !== operation) return
      pending.current = null
      setBusy(false)
      setWriteError('알림을 읽음 처리하지 못했습니다. 다시 시도해 주세요.')
    }
  }

  async function openStore(storeId) {
    if (pending.current) return
    const operation = { kind: 'storeNavigation' }
    pending.current = operation
    setBusy(true)
    setNavigationError(null)
    setWriteError('')
    try {
      const target = await getStore(storeId)
      if (pending.current !== operation) return
      if (String(target?.id) !== storeId) throw new Error('이동할 점포를 확인할 수 없습니다.')
      const previousStoreId = getSelectedStoreId(account.accountId)
      markStoreSelected(account.accountId, storeId)
      if (getSelectedStoreId(account.accountId) !== storeId) throw new Error('점포 선택을 저장할 수 없습니다.')
      try {
        navigate(routes.storeItems(storeId))
      } catch (error) {
        if (getSelectedStoreId(account.accountId) === storeId) markStoreSelected(account.accountId, previousStoreId)
        throw error
      }
    } catch (error) {
      if (pending.current === operation) setNavigationError(error)
    } finally {
      if (pending.current === operation) {
        pending.current = null
        setBusy(false)
      }
    }
  }

  function changePage(page) {
    if (!pending.current) void loadPage(page)
  }

  const countLabel = unreadCount == null ? '' : BigInt(unreadCount).toLocaleString('ko-KR')
  const hasUnread = unreadCount != null && BigInt(unreadCount) > 0n
  const { data, page, status } = view
  const countDescription = status === 'failed' ? '마지막 확인 미열람' : '미열람'
  const hasNextPage = data && (page + 1n) * BigInt(data.size) < BigInt(data.totalElements)

  return (
    <div ref={container} className="relative ml-auto">
      <button ref={trigger} type="button" aria-label={countLabel ? `알림, ${countDescription} ${countLabel}건` : '알림'}
        aria-expanded={open} aria-controls={panelId}
        className="relative flex h-10 min-w-10 items-center justify-center gap-1 rounded-lg border border-[#c9d6cb] px-2 text-[#204d35] hover:bg-[#f5f7f3]"
        onClick={() => {
          if (open) return closePanel()
          if (status === 'ready') changePage(0n)
          setOpen(true)
        }}>
        <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8"
          strokeLinecap="round" strokeLinejoin="round" className="h-5 w-5 shrink-0">
          <path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4" />
        </svg>
        {hasUnread && <span aria-hidden="true" className="rounded-full bg-[#204d35] px-1.5 text-xs font-bold text-white">{countLabel}</span>}
      </button>
      <section id={panelId} hidden={!open} aria-labelledby={`${panelId}-title`}
        className="absolute right-0 top-full z-20 mt-2 w-[min(24rem,calc(100vw-2.5rem))] rounded-xl border border-[#dce4dc] bg-white p-3 text-sm shadow-lg">
        {open && <>
          <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
            <h2 id={`${panelId}-title`} className="text-base font-semibold text-[#193c2b]">알림</h2>
            <button type="button" className={actionStyle} disabled={status !== 'ready' || busy || !hasUnread}
              onClick={() => void markRead(markAllNotificationsRead)}>전체 읽음</button>
          </div>
          <StatusMessage error>{writeError}</StatusMessage>
          {navigationError && <AccessErrorNotice error={navigationError} account={account} />}
          {status === 'loading' && <p role="status" className="px-2 py-4">알림을 불러오는 중입니다.</p>}
          {status === 'failed' && <>
            <StatusMessage error>알림을 불러오지 못했습니다.</StatusMessage>
            <button type="button" className={actionStyle} onClick={() => changePage(page)}>다시 시도</button>
          </>}
          {status === 'ready' && (data.items.length === 0
            ? <p role="status" className="px-2 py-4">표시할 알림이 없습니다.</p>
            : <ul aria-label="알림 목록" className="grid max-h-[min(45dvh,24rem)] gap-1 overflow-y-auto">
              {data.items.map(item => (
                <li key={item.id} className={`flex items-center justify-between gap-2 rounded-lg px-2 py-2 ${item.readAt == null ? 'bg-[#f0f6ef]' : ''}`}>
                  <div className="min-w-0">
                    <NotificationTitle item={item} disabled={busy} onOpenStore={openStore} />
                    <p className="break-words text-xs text-[#405b48]">
                      {item.storeId == null ? '전체 점포' : String(item.storeId) === currentStoreId
                        ? store.name : displayName(names, `store:${item.storeId}`, '점포')}
                      {item.itemId != null && ` · ${displayName(names, `item:${item.storeId}:${item.itemId}`, '품목')}`}
                    </p>
                    <time dateTime={item.notifiedAt} className="text-xs text-[#405b48]">{dateTime.format(new Date(item.notifiedAt))}</time>
                  </div>
                  {item.readAt == null
                    ? <button type="button" className={`${actionStyle} shrink-0`} disabled={busy}
                      aria-label={`${notificationTitle(item.type)} 읽음 처리`} onClick={() => void markRead(() => markNotificationRead(item.id))}>읽음 처리</button>
                    : <span className="shrink-0 text-xs text-[#405b48]">읽음</span>}
                </li>
              ))}
            </ul>)}
          {status === 'ready' && (page > 0n || hasNextPage) && <div role="group" aria-label="알림 페이지" className="mt-2 flex items-center justify-between gap-2 border-t border-[#dce4dc] pt-2">
            <button type="button" className={actionStyle} disabled={busy || page === 0n} onClick={() => changePage(page - 1n)}>이전</button>
            <span>{(page + 1n).toLocaleString('ko-KR')} 페이지</span>
            <button type="button" className={actionStyle} disabled={busy || !hasNextPage} onClick={() => changePage(page + 1n)}>다음</button>
          </div>}
        </>}
      </section>
    </div>
  )
}
