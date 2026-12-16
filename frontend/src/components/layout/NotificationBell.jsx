import { useCallback, useEffect, useRef, useState } from 'react'
import { StatusMessage } from '../ui/StatusMessage.jsx'
import { markStoreSelected } from '../../pages/stores/storeSelectionState.js'

async function notificationApi() {
  return import('../../api/notificationApi.js')
}

const PAGE_SIZE = 10
const typeLabels = {
  STOCK_SHORTAGE: '재고 부족',
  STOCK_EXCESS: '재고 과잉',
  ENTITLEMENT_EXPIRY: '이용권 만료 예정',
}

/** 점주의 헤더 미열람 수와 알림 읽음·이동 패널을 제공한다. */
export function NotificationBell({ account }) {
  const [open, setOpen] = useState(false)
  const [items, setItems] = useState([])
  const [unreadCount, setUnreadCount] = useState(0)
  const [totalElements, setTotalElements] = useState(0)
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState()
  const [busy, setBusy] = useState(false)
  const mounted = useRef(false)
  const panelId = 'header-notification-panel'

  const load = useCallback(async ({ nextPage = 0, append = false } = {}) => {
    setLoading(true)
    setError(undefined)
    try {
      const { listNotifications } = await notificationApi()
      const result = await listNotifications({ page: nextPage, size: PAGE_SIZE })
      if (!mounted.current) return
      setItems(current => append ? [...current, ...result.items] : result.items)
      setUnreadCount(result.unreadCount)
      setTotalElements(result.totalElements)
      setPage(nextPage)
    } catch (failure) {
      if (mounted.current) setError(failure)
    } finally {
      if (mounted.current) setLoading(false)
    }
  }, [])

  useEffect(() => {
    mounted.current = true
    void load()
    return () => { mounted.current = false }
  }, [load])

  async function markOne(id) {
    if (busy) return false
    setBusy(true)
    setError(undefined)
    try {
      const { readNotification } = await notificationApi()
      const result = await readNotification(id)
      setItems(current => current.map(item => item.id === id
        ? { ...item, readAt: item.readAt ?? new Date().toISOString() }
        : item))
      setUnreadCount(result.unreadCount)
      return true
    } catch (failure) {
      setError(failure)
      return false
    } finally {
      setBusy(false)
    }
  }

  async function markAll() {
    if (busy || unreadCount === 0) return
    setBusy(true)
    setError(undefined)
    try {
      const { readAllNotifications } = await notificationApi()
      const result = await readAllNotifications()
      const now = new Date().toISOString()
      setItems(current => current.map(item => ({ ...item, readAt: item.readAt ?? now })))
      setUnreadCount(result.unreadCount)
    } catch (failure) {
      setError(failure)
    } finally {
      setBusy(false)
    }
  }

  function destination(item) {
    if (item.type === 'ENTITLEMENT_EXPIRY') return '/billing'
    if (!item.storeId) return '/stores'
    return `/stores/${item.storeId}/items`
  }

  async function followNotification(event, item) {
    event.preventDefault()
    if (busy) return
    if (item.readAt || await markOne(item.id)) {
      const activeStoreIds = account?.ownerContext?.activeStoreIds ?? []
      if (item.storeId && activeStoreIds.some(id => String(id) === String(item.storeId))) {
        markStoreSelected(account?.accountId, item.storeId)
      }
      setOpen(false)
      location.assign(destination(item))
    }
  }

  async function toggle() {
    const next = !open
    setOpen(next)
    if (next) await load()
  }

  async function loadMore() {
    if (loading || items.length >= totalElements) return
    await load({ nextPage: page + 1, append: true })
  }

  return <div className="relative">
    <button type="button" aria-label={`알림, 미열람 ${unreadCount}건`} aria-expanded={open} aria-controls={panelId}
      onClick={toggle} className="relative inline-flex size-10 items-center justify-center rounded-full border border-[#c9d6cb] text-[#204d35] hover:bg-[#f5f7f3]">
      <svg aria-hidden="true" viewBox="0 0 24 24" className="size-5" fill="none" stroke="currentColor" strokeWidth="1.8">
        <path strokeLinecap="round" strokeLinejoin="round" d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4" />
      </svg>
      {unreadCount > 0 && <span aria-hidden="true" className="absolute -right-1 -top-1 min-w-5 rounded-full bg-[#b53c32] px-1 text-center text-xs font-bold leading-5 text-white">
        {unreadCount > 99 ? '99+' : unreadCount}
      </span>}
    </button>
    {open && <section id={panelId} aria-label="헤더 알림" className="absolute right-0 z-30 mt-2 max-h-[min(75vh,36rem)] w-[min(22rem,calc(100vw-2.5rem))] overflow-y-auto rounded-xl border border-[#dce4dc] bg-white p-4 shadow-xl">
      <div className="mb-3 flex items-center justify-between gap-3">
        <h2 className="text-lg font-bold">알림</h2>
        <span className="text-sm text-[#405b48]">미열람 {unreadCount}건</span>
      </div>
      {unreadCount > 0 && <button type="button" disabled={busy} onClick={markAll}
        className="mb-3 text-sm font-semibold text-[#204d35] underline disabled:opacity-50">전체 읽음</button>}
      {error && <div className="space-y-2"><StatusMessage error>알림을 불러오거나 처리하지 못했습니다.</StatusMessage>
        <button type="button" onClick={() => load()} className="text-sm font-semibold text-[#204d35] underline">다시 조회</button></div>}
      {!error && loading && items.length === 0 && <StatusMessage>알림을 불러오는 중입니다.</StatusMessage>}
      {!error && !loading && items.length === 0 && <StatusMessage>새 알림이 없습니다.</StatusMessage>}
      {!error && items.length > 0 && <ul className="divide-y divide-[#e5ebe5]">
        {items.map(item => <li key={item.id} className={`py-3 ${item.readAt ? 'opacity-70' : ''}`}>
          <div className="flex items-start justify-between gap-2">
            <a href={destination(item)} onClick={event => void followNotification(event, item)}
              className="min-w-0 flex-1 rounded focus:outline-2 focus:outline-offset-2 focus:outline-[#204d35]">
              <span className="block font-semibold">{typeLabels[item.type] ?? '재고 알림'}</span>
              <span className="mt-1 block text-xs text-[#5d6f62]">
                {item.storeId ? `점포 ${item.storeId}${item.itemId ? ` · 품목 ${item.itemId}` : ''}` : '전체 점포'}
              </span>
              <time className="mt-1 block text-xs text-[#5d6f62]" dateTime={item.notifiedAt}>
                {new Date(item.notifiedAt).toLocaleString('ko-KR')}
              </time>
            </a>
            {!item.readAt && <button type="button" disabled={busy} onClick={() => void markOne(item.id)}
              aria-label={`${typeLabels[item.type] ?? '알림'} 읽음 처리`} className="shrink-0 text-xs font-semibold text-[#204d35] underline disabled:opacity-50">읽음</button>}
          </div>
        </li>)}
      </ul>}
      {items.length < totalElements && <button type="button" disabled={loading || busy} onClick={loadMore}
        className="mt-3 w-full rounded-lg border border-[#c9d6cb] px-3 py-2 text-sm font-semibold text-[#204d35] disabled:opacity-50">
        {loading ? '불러오는 중…' : '이전 알림 더 보기'}
      </button>}
    </section>}
  </div>
}
