import { useEffect, useMemo, useState } from 'react'
import { AppLayout } from '../../components/layout/AppLayout.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { getCurrentAccount } from '../../api/accountApi.js'
import { getStore } from '../../api/storeApi.js'
import { getSessionSnapshot } from '../../auth/session.js'
import { getSelectedStoreId } from '../stores/storeSelectionState.js'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { OwnerBoardPage } from './OwnerBoardPage.jsx'
import { createHandoverBoard } from '../../api/handoverBoardApi.js'
import { routes } from '../../app/routes.js'

const categories = { GENERAL: '일반', INVENTORY: '재고', FACILITY: '시설', CUSTOMER_SERVICE: '고객 응대' }
const denied = code => Object.assign(new Error('현재 점포 접근 상태를 다시 확인해 주세요.'), { code })

/** 점포별 접근 경계에서 메타데이터와 요청을 함께 폐기하고 공통 권한·이용권 안내를 제공한다. */
export function HandoverRouteFrame({ account, storeId, path, boardRoute, notice }) {
  const generation = getSessionSnapshot().generation
  const accountScope = account.role === 'STAFF'
    ? `${account.entitlementActive}:${account.staffContext?.storeId}:${account.staffContext?.storeName}` : ''
  const key = `${generation}:${account.role}:${account.accountId}:${storeId}:${path}:${accountScope}`
  const scope = useMemo(() => ({ allowed: false, live: true }), [key])
  const [state, setState] = useState({})
  const [retry, setRetry] = useState(0)
  const visible = state.key === key ? state : {}
  const ready = visible.status === 'ready'

  /** 이전 문서·로그인·점포의 응답은 상태를 갱신하지 못한다. */
  function current() {
    const session = getSessionSnapshot()
    return scope.live && location.pathname === path && session.generation === generation
      && session.status === 'authenticated'
  }
  function selected() {
    return account.role !== 'OWNER' || getSelectedStoreId(account.accountId) === String(storeId)
  }

  const api = useMemo(() => createHandoverBoard(storeId, () => {
    if (!current() || !scope.allowed || !selected()) throw denied('SCOPE_CHANGED')
  }, async error => {
    if (!current() || !scope.allowed) return
    // 글·댓글과 검색 결과를 먼저 제거하고 현재 계정 조회 결과를 기다린다.
    scope.allowed = false
    setState({ key, status: 'checking' })
    let failure = error
    if (account.role === 'STAFF' && error.code === 'ACCESS_DENIED') {
      try {
        const latest = await getCurrentAccount()
        if (String(latest.staffContext?.storeId ?? '') === String(storeId) && !latest.entitlementActive) {
          failure = denied('ENTITLEMENT_REQUIRED')
        }
      } catch (reason) {
        failure = reason
      }
    }
    if (current()) setState({ key, status: 'failed', error: failure })
  }), [scope])

  useEffect(() => {
    let active = true
    scope.live = true
    scope.allowed = false
    setState({ key, status: 'checking' })
    async function load() {
      if (!selected()) throw denied('ACCESS_DENIED')
      if (account.role === 'STAFF') {
        const latest = await getCurrentAccount()
        if (latest.role !== 'STAFF' || String(latest.staffContext?.storeId ?? '') !== String(storeId)) {
          throw denied('ACCESS_DENIED')
        }
        if (!latest.entitlementActive) throw denied('ENTITLEMENT_REQUIRED')
        if (!latest.staffContext.storeName) throw new Error('배정 점포명을 확인하지 못했습니다.')
        return { account: latest, store: { id: storeId, name: latest.staffContext.storeName } }
      }
      const store = await getStore(storeId)
      if (String(store.id) !== String(storeId)) throw denied('RESOURCE_NOT_FOUND')
      return { account, store }
    }
    load().then(context => {
      if (active && current() && selected()) {
        scope.allowed = true
        setState({ key, status: 'ready', ...context })
      }
    }).catch(error => {
      if (active && current()) setState({ key, status: 'failed', error })
    })
    function selectionChanged() {
      if (!selected()) {
        scope.allowed = false
        setState({ key, status: 'failed', error: denied('ACCESS_DENIED') })
      }
    }
    window.addEventListener('storage', selectionChanged)
    return () => {
      active = false
      scope.allowed = false
      scope.live = false
      window.removeEventListener('storage', selectionChanged)
    }
  }, [scope, retry])

  const board = useMemo(() => ready ? {
    api, categories, base: routes.storeHandover(storeId), title: '인수인계 게시판',
    disclosure: { role: visible.account.role, scope: `${visible.store.name} 점포 구성원` },
  } : null, [api, ready, visible.account, visible.store, storeId])
  const accessError = ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(visible.error?.code)
  return <AppLayout account={ready ? visible.account : { ...account, staffContext: null }} path={path}
    store={ready ? visible.store : undefined} wide>
    {notice && <StatusMessage error={notice.kind === 'failed'}>{notice.message}</StatusMessage>}
    {!visible.status || visible.status === 'checking' ? <StatusMessage>점포 접근 상태를 확인하는 중입니다.</StatusMessage> : null}
    {visible.status === 'failed' && (accessError
      ? <AccessErrorPage error={visible.error} account={account} />
      : <div className="space-y-3"><FormError error={visible.error} /><Button onClick={() => setRetry(value => value + 1)}>다시 확인</Button></div>)}
    {ready && <section className="space-y-5">
      <p className="whitespace-pre-wrap break-words text-lg font-semibold">{visible.store.name}</p>
      <OwnerBoardPage key={key} account={visible.account} boardRoute={boardRoute} board={board} />
    </section>}
  </AppLayout>
}
