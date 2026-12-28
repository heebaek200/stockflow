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

/** 최신 계정에서 다른 배정 점포의 이용 가능 상태가 확인된 경우 이름 없이 복귀 메뉴만 제공한다. */
function returnMenuAccount(latest, storeId) {
  if (latest.role !== 'STAFF' || !latest.staffContext?.storeId) return null
  if (latest.entitlementActive !== true) return { ...latest, staffContext: { ...latest.staffContext, storeName: null } }
  if (String(latest.staffContext.storeId) === String(storeId)) return null
  return { ...latest, staffContext: { ...latest.staffContext, storeName: null } }
}

/** 점포별 접근 경계에서 메타데이터와 요청을 함께 폐기하고 공통 권한·이용권 안내를 제공한다. */
export function HandoverRouteFrame({ account, storeId, path, boardRoute, notice }) {
  const generation = getSessionSnapshot().generation
  const accountScope = account.role === 'STAFF'
    ? `${account.entitlementActive}:${account.staffContext?.storeId}:${account.staffContext?.storeName}` : ''
  const key = `${generation}:${account.role}:${account.accountId}:${storeId}:${path}:${accountScope}`
  const scope = useMemo(() => ({ allowed: false, live: true, controller: null }), [key])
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
    const signal = scope.controller?.signal
    // 글·댓글과 검색 결과를 먼저 제거하고 현재 계정 조회 결과를 기다린다.
    scope.allowed = false
    setState({ key, status: 'checking' })
    let failure = error
    let returnAccount = null
    if (account.role === 'STAFF' && error.code === 'ACCESS_DENIED') {
      try {
        const latest = await getCurrentAccount({ signal })
        returnAccount = returnMenuAccount(latest, storeId)
        if (String(latest.staffContext?.storeId ?? '') === String(storeId) && !latest.entitlementActive) {
          failure = { code: 'ENTITLEMENT_REQUIRED', traceId: error.traceId }
        }
      } catch (reason) {
        failure = reason
      }
    }
    if (current() && !signal?.aborted) setState({ key, status: 'failed', error: failure, returnAccount })
  }), [scope])

  useEffect(() => {
    let active = true
    const controller = new AbortController()
    const { signal } = controller
    scope.controller = controller
    scope.live = true
    scope.allowed = false
    setState({ key, status: 'checking' })
    async function load() {
      if (!selected()) throw denied('ACCESS_DENIED')
      if (account.role === 'STAFF') {
        const latest = await getCurrentAccount({ signal })
        if (latest.role !== 'STAFF') {
          throw denied('ACCESS_DENIED')
        }
        if (String(latest.staffContext?.storeId ?? '') !== String(storeId)) {
          return { error: denied('ACCESS_DENIED'), returnAccount: returnMenuAccount(latest, storeId) }
        }
        if (!latest.entitlementActive) {
          return { error: denied('ENTITLEMENT_REQUIRED'), returnAccount: returnMenuAccount(latest, storeId) }
        }
        if (!latest.staffContext.storeName) throw new Error('배정 점포명을 확인하지 못했습니다.')
        return { account: latest, store: { id: storeId, name: latest.staffContext.storeName } }
      }
      const store = await getStore(storeId, { signal })
      if (String(store.id) !== String(storeId)) throw denied('RESOURCE_NOT_FOUND')
      return { account, store }
    }
    load().then(context => {
      if (active && !signal.aborted && current() && selected()) {
        scope.allowed = !context.error
        setState({ key, status: context.error ? 'failed' : 'ready', ...context })
      }
    }).catch(error => {
      if (active && !signal.aborted && current()) setState({ key, status: 'failed', error })
    })
    function selectionChanged() {
      if (!selected()) {
        controller.abort()
        scope.allowed = false
        setState({ key, status: 'failed', error: denied('ACCESS_DENIED') })
      }
    }
    window.addEventListener('storage', selectionChanged)
    return () => {
      active = false
      scope.allowed = false
      scope.live = false
      controller.abort()
      if (scope.controller === controller) scope.controller = null
      window.removeEventListener('storage', selectionChanged)
    }
  }, [scope, retry])

  const board = useMemo(() => ready ? {
    api, categories, defaultCategory: 'GENERAL', base: routes.storeHandover(storeId), title: '인수인계 게시판', storeName: visible.store.name,
    deletePermission: 'canDelete',
    disclosure: { role: visible.account.role, scope: `${visible.store.name} 점포 구성원` },
  } : null, [api, ready, visible.account, visible.store, storeId])
  const accessError = ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(visible.error?.code)
  const checking = !visible.status || visible.status === 'checking'
  return <AppLayout account={ready ? visible.account : visible.returnAccount ?? { ...account, staffContext: null }} path={path}
    storeId={visible.returnAccount?.staffContext.storeId}
    store={ready ? visible.store : undefined} wide hideWorkMenu={checking}>
    {notice && <StatusMessage error={['failed', 'expired'].includes(notice.kind)} traceId={notice.traceId}>{notice.message}</StatusMessage>}
    {checking && <StatusMessage kind="loading">점포 접근 상태를 확인하는 중입니다.</StatusMessage>}
    {visible.status === 'failed' && (accessError
      ? <AccessErrorPage error={visible.error} account={visible.returnAccount ?? account} />
      : <div className="space-y-3"><FormError error={visible.error} /><Button onClick={() => setRetry(value => value + 1)}>다시 확인</Button></div>)}
    {ready && <OwnerBoardPage key={key} account={visible.account} boardRoute={boardRoute} board={board} />}
  </AppLayout>
}
