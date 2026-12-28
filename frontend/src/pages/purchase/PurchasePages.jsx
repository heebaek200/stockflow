import { useCallback, useEffect, useRef, useState } from 'react'
import * as api from '../../api/purchaseApi.js'
import { listItems } from '../../api/inventoryApi.js'
import { Button } from '../../components/ui/Button.jsx'
import { useDeleteConfirmation } from '../../components/ui/Dialogs.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { routes } from '../../app/routes.js'
import { EntryCard, EntryLayout } from '../inventory/EntryLayout.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { AccessErrorNotice, EntitlementNotice } from '../AccessErrorPage.jsx'
import { OrderForm, SupplierForm } from './PurchaseForms.jsx'
import { canChangePurchase, recommendationTransferError } from './purchaseForm.js'
import { OrderHistory, PurchaseDetail, SupplierList } from './PurchaseHistory.jsx'
import { usePagedList } from '../../hooks/usePagedList.js'
import { consumeRecommendationTransfer } from './recommendationTransfer.js'
import { validateRecommendationTransfer } from './recommendationValidation.js'
export function SuppliersPage(props) { return <PurchasePage {...props} /> }
export function OrdersPage(props) { return <PurchasePage {...props} orders /> }

/** 점주 확인 후에만 목록을 조회하고 계정·점포 변경 시 입력과 선택을 함께 폐기한다. */
function PurchasePage(props) {
  if (props.account?.role !== 'OWNER') return <AccessErrorPage error={{ code: 'ACCESS_DENIED' }} account={props.account} />
  return <PurchaseWorkspace key={`${props.account.accountId}:${props.storeId}`} {...props} />
}

/** 필터 품목과 입력용 거래처를 따로 조회하고, 재시도 중에는 이전 선택과 초안을 유지한다. */
function useOrderChoices(enabled, load, revision) {
  const [state, setState] = useState({ pending: enabled })
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    if (!enabled) return
    const controller = new AbortController()
    const { signal } = controller
    setState(current => ({ ...current, pending: true, error: undefined }))
    api.loadChoices(load, { signal }).then(data => {
      if (!signal.aborted) setState({ data, pending: false })
    }).catch(error => {
      if (!signal.aborted) setState(current => ({ ...current, pending: false, error }))
    })
    return () => controller.abort()
  }, [enabled, load, revision, attempt])
  return { ...state, retry: () => setAttempt(value => value + 1) }
}

/** 조회가 실패한 선택지만 다시 요청한다. */
function ChoiceStatus({ label, choices }) {
  if (choices.pending) return <StatusMessage kind="loading">{label} 목록을 확인하는 중입니다.</StatusMessage>
  if (!choices.error) return null
  return <div className="grid gap-2"><FormError error={choices.error} />
    <Button secondary onClick={choices.retry}>{label} 다시 조회</Button></div>
}

/**
 * 발주 화면에 진입할 때 토큰을 한 번만 소비하고 주소에서 제거한다.
 * 검증이 끝날 때까지 신규 폼을 보류해 뒤늦은 응답이 작성 중인 값을 덮어쓰지 않도록 한다.
 */
function useRecommendationTransfer(orders, storeId, onWriteDenied) {
  const [token] = useState(() => orders
    ? new URLSearchParams(location.hash.slice(1)).get('recommendation')
    : null)
  const [state, setState] = useState({ pending: Boolean(token) })
  const received = useRef()

  useEffect(() => {
    if (!token) return

    const controller = new AbortController()
    const { signal } = controller

    async function receive() {
      try {
        if (received.current === undefined) {
          received.current = consumeRecommendationTransfer(token) ?? null
          history.replaceState(history.state, '', location.pathname + location.search)
        }

        const recommendation = received.current
        if (!recommendation) {
          setState({ pending: false, error: '이미 사용했거나 유효하지 않은 추천 정보입니다.' })
          return
        }

        const { error, denied } = await validateRecommendationTransfer(recommendation, storeId, signal)
        if (signal.aborted) return
        if (denied) {
          onWriteDenied(denied)
          setState({ pending: false })
          return
        }
        setState(error ? { pending: false, error } : { pending: false, recommendation })
      } catch {
        if (!signal.aborted) {
          setState({ pending: false, error: '추천 정보를 불러오지 못했습니다.' })
        }
      }
    }

    void receive()
    return () => controller.abort()
  }, [token, storeId, onWriteDenied])

  return state
}

/** 거래처와 발주의 목록·상세·편집 생명주기를 같은 규칙으로 유지한다. */
function PurchaseWorkspace({ account, storeId, orders = false, managementStoreNotice }) {
  const label = orders ? '발주' : '거래처'
  const load = useCallback(({ filters, ...paging }) => {
    const query = { ...filters, ...paging }
    return orders ? api.listOrders(storeId, query) : api.listSuppliers(query)
  }, [orders, storeId])
  const list = usePagedList(load)
  const [selected, setSelected] = useState()
  const [detail, setDetail] = useState({})
  const [detailRevision, setDetailRevision] = useState(0)
  const [editor, setEditor] = useState()
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)
  const mutation = useRef(false)
  const isMutationPending = () => mutation.current
  const [writeDenied, setWriteDenied] = useState(false)
  const [choiceRevision, setChoiceRevision] = useState(0)
  const [knownItems, setKnownItems] = useState([])
  const remove = useRequestState()
  const canEdit = canChangePurchase(account) && !writeDenied
  const confirmDelete = useDeleteConfirmation(canEdit ? selected : undefined)

  const loadItems = useCallback(query => listItems(storeId, query), [storeId])
  const items = useOrderChoices(orders, loadItems, choiceRevision)
  const suppliers = useOrderChoices(orders && canEdit, api.listSuppliers, choiceRevision)
  const transfer = useRecommendationTransfer(orders, storeId, setWriteDenied)

  useEffect(() => {
    if (!selected) return
    let active = true
    const controller = new AbortController()
    setDetail({ pending: true })
    const read = orders
      ? api.getOrder(storeId, selected, { signal: controller.signal })
      : api.getSupplier(selected, { signal: controller.signal })
    read.then(value => { if (active) setDetail({ value }) })
      .catch(error => { if (active) setDetail({ error }) })
    return () => {
      active = false
      controller.abort()
    }
  }, [selected, orders, storeId, detailRevision])

  useEffect(() => {
    if (!orders || !list.result) return
    setKnownItems(current => {
      const all = new Map(current.map(item => [String(item.id), item]))
      for (const order of list.result.items) for (const row of order.items) all.set(String(row.itemId), { id: row.itemId, name: row.itemName })
      return [...all.values()]
    })
  }, [orders, list.result])

  function close() {
    setSelected(undefined)
    setDetail({})
    setEditor(undefined)
    remove.clearError()
    setNotice('')
  }
  function select(id, mode) {
    if (mutation.current) return
    close()
    setSelected(String(id))
    setEditor(mode)
  }
  function edit() {
    remove.clearError()
    setNotice('')
    setEditor('edit')
    if (orders) setChoiceRevision(current => current + 1)
  }

  /** 새 발주는 입력 카드만 비우고, 수정은 저장 응답으로 열린 상세를 갱신한다. */
  async function save(values) {
    if (mutation.current || !canEdit) return
    mutation.current = true
    setBusy(true)
    setNotice('')
    remove.clearError()
    try {
      const editing = editor === 'edit'
      const value = orders
        ? editing ? await api.updateOrder(storeId, selected, values) : await api.createOrder(storeId, values)
        : editing ? await api.updateSupplier(selected, values) : await api.createSupplier(values)
      if (editing) setDetail({ value })
      setEditor(undefined)
      setNotice(label + (editing ? ' 수정 사항을 저장했습니다.' : ' 등록을 완료했습니다.'))
      if (editing) list.refresh()
      else list.refresh(0)
      if (orders) setChoiceRevision(current => current + 1)
    } catch (error) {
      if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(error.code)) setWriteDenied(error)
      if (orders) setChoiceRevision(value => value + 1)
      throw error
    } finally {
      mutation.current = false
      setBusy(false)
    }
  }
  async function deleteSelected() {
    if (!canEdit || busy || mutation.current) return
    const message = orders ? '이 발주 기록을 삭제하시겠습니까? 현재고와 실입고는 변경되지 않습니다.'
      : '이 거래처를 삭제하시겠습니까? 과거 발주의 참조는 보존됩니다.'
    if (!await confirmDelete(label + ' 삭제', message)) return
    if (mutation.current) return
    setNotice('')
    mutation.current = true
    setBusy(true)
    try {
      const success = await remove.run(async () => {
        try { await (orders ? api.deleteOrder(storeId, selected) : api.deleteSupplier(selected)); return true }
        catch (error) { if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(error.code)) setWriteDenied(error); throw error }
      })
      if (success) {
        close()
        list.refresh()
        setNotice(label + ' 삭제를 완료했습니다.')
      }
    } finally { mutation.current = false; setBusy(false) }
  }

  const value = detail.value
  const locked = busy || remove.pending
  const dialog = selected || editor === 'create'
  const title = label + (editor === 'create' ? ' 등록' : editor ? ' 수정' : ' 상세')
  const deleteAction = canEdit && selected && <Button danger disabled={locked} onClick={deleteSelected}>
    <Icon name="trash" size={16} />{label} 삭제
  </Button>
  const feedback = <>
    {notice && <StatusMessage kind="success">{notice}</StatusMessage>}
    {writeDenied?.code === 'ENTITLEMENT_REQUIRED' && <EntitlementNotice account={writeDenied.account ?? account} error={writeDenied} />}
    {writeDenied?.code === 'ACCESS_DENIED' && <AccessErrorNotice error={writeDenied} account={account} />}
    {!writeDenied && !canEdit && account?.role === 'OWNER'
      ? <EntitlementNotice account={account} expired={account.ownerContext?.entitlementState === 'INACTIVE'} />
      : !writeDenied && !canEdit && <StatusMessage>현재 조회만 가능합니다. 기록 변경에는 유효한 이용권과 점주 권한이 필요합니다.</StatusMessage>}
  </>
  const controls = {
    disabled: locked || !canEdit, onSave: save, isMutationPending, deleteAction,
    onCancel: () => { if (editor === 'edit') { setEditor(undefined); remove.clearError() } else close() },
  }
  /** 선택지 재조회 중에는 폼을 유지해 실패한 요청의 입력값을 보존한다. */
  function orderFields(order) {
    const unavailable = items.pending || suppliers.pending || Boolean(items.error || suppliers.error)
    const recommendation = order ? undefined : transfer.recommendation
    const recommendedItem = recommendation && items.data?.find(item => String(item.id) === recommendation.itemId)
    const transferError = transfer.error || (recommendation && items.data
      ? recommendationTransferError(recommendation, storeId, account, recommendedItem)
      : null)
    return <>
      {!order && transfer.pending && <StatusMessage kind="loading">추천 정보를 확인하는 중입니다.</StatusMessage>}
      {!order && transferError && <StatusMessage error>{transferError}</StatusMessage>}
      <ChoiceStatus label="품목" choices={items} />
      {canEdit && <ChoiceStatus label="거래처" choices={suppliers} />}
      {canChangePurchase(account) && items.data && suppliers.data && (order || !transfer.pending) &&
        <OrderForm {...controls} order={order} storeId={storeId} suppliers={suppliers.data} items={items.data}
          recommendation={transferError ? undefined : recommendation} onWriteDenied={setWriteDenied}
          disabled={controls.disabled || unavailable || (!order && Boolean(dialog))} />}
    </>
  }

  return <>
    {orders ? <EntryLayout title="발주" history={
      <OrderHistory list={list} items={apiOptions(items.data ?? [], knownItems)} locked={locked}
        onSearch={list.setFilters} selected={selected} onSelect={select} />
    }>
      <EntryCard title="발주" icon="cart" tools={<div className="ml-auto flex flex-wrap items-center gap-x-2">
        <a className="purchase-link" href={routes.storeRecommendations(storeId)}
          target="_blank" rel="noopener noreferrer" aria-label="발주 추천 (새 탭)">
          <Icon name="spark" size={16} />발주 추천</a>
        <a className="purchase-link" href={routes.storeManagement(routes.suppliers, storeId)}><Icon name="truck" size={16} />거래처 관리</a>
      </div>}>
        {!dialog && feedback}
        {orderFields()}
      </EntryCard>
    </EntryLayout> : <section className="space-y-4">
      <header className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="page-title">거래처</h1>
        {canEdit && <Button aria-haspopup="dialog" className="supplier-create" disabled={locked}
          onClick={() => { close(); setEditor('create') }}><Icon name="plus" size={16} />거래처 등록</Button>}
      </header>
      {!dialog && managementStoreNotice}
      {!dialog && feedback}
      <SupplierList list={list} onSelect={select} canEdit={canEdit} locked={locked} />
    </section>}

    {dialog && <DetailDialog title={title} icon={<Icon name={orders ? 'cart' : 'truck'} />}
      busy={locked} onClose={() => { if (!mutation.current) close() }}
      focusSelector={editor && !orders && !detail.pending ? 'input[name="name"]' : 'h2'}
      fallbackSelector={orders ? '.entry-filters summary' : '.supplier-create, .supplier-info'}>
      <div className="grid min-w-0 gap-3">
        {managementStoreNotice}
        {feedback}
        {detail.pending && <StatusMessage kind="loading">상세를 불러오는 중입니다.</StatusMessage>}
        {detail.error && <><FormError error={detail.error} />
          <Button secondary onClick={() => setDetailRevision(current => current + 1)}>상세 다시 조회</Button></>}
        {editor && (editor === 'create' || value) && (orders ? orderFields(value)
          : <SupplierForm {...controls} supplier={value} />)}
        {!editor && value && <PurchaseDetail value={value} orders={orders} label={label} canEdit={canEdit}
          locked={locked} onEdit={edit} deleteAction={deleteAction} />}
        {!['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(remove.error?.code) && <FormError error={remove.error} />}
      </div>
    </DetailDialog>}
  </>
}

/** 비활성화된 품목도 이미 확인한 이력에서는 계속 검색할 수 있다. */
function apiOptions(active, known) {
  const merged = new Map(known.map(row => [String(row.id), row]))
  active.forEach(row => merged.set(String(row.id), row))
  return [...merged.values()]
}
