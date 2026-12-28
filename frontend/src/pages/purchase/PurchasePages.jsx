import { t } from '../../i18n/index.js'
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
import { OrderForm, SupplierForm } from './PurchaseForms.jsx'
import { canChangePurchase } from './purchaseForm.js'
import { OrderHistory, PurchaseDetail, SupplierList } from './PurchaseHistory.jsx'
import { usePagedList } from '../../hooks/usePagedList.js'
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
  if (choices.pending) return <StatusMessage kind="loading">{label}{" " + t("purchasepages.checkingList")}</StatusMessage>
  if (!choices.error) return null
  return <div className="grid gap-2"><FormError error={choices.error} />
    <Button secondary onClick={choices.retry}>{label}{" " + t("boardcontrols.reload")}</Button></div>
}

/** 거래처와 발주의 목록·상세·편집 생명주기를 같은 규칙으로 유지한다. */
function PurchaseWorkspace({ account, storeId, orders = false }) {
  const label = orders ? t("layoutnavigation.purchaseOrders") : t("layoutnavigation.supplier")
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
      setNotice(label + (editing ? " " + t("purchasepages.changesSaved") : " " + t("purchasepages.registrationCompleted")))
      if (editing) list.refresh()
      else list.refresh(0)
      if (orders) setChoiceRevision(current => current + 1)
    } catch (error) {
      if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(error.code)) setWriteDenied(true)
      if (orders) setChoiceRevision(value => value + 1)
      throw error
    } finally {
      mutation.current = false
      setBusy(false)
    }
  }
  async function deleteSelected() {
    if (!canEdit || busy || mutation.current) return
    const message = orders ? t("purchasepages.deleteThisOrderRecordCurrentStockAndGoodsReceipts")
      : t("purchasepages.deleteThisSupplierReferencesInPastOrdersArePreserved")
    if (!await confirmDelete(label + " " + t("ownerboardpage.delete"), message)) return
    if (mutation.current) return
    setNotice('')
    mutation.current = true
    setBusy(true)
    try {
      const success = await remove.run(async () => {
        try { await (orders ? api.deleteOrder(storeId, selected) : api.deleteSupplier(selected)); return true }
        catch (error) { if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(error.code)) setWriteDenied(true); throw error }
      })
      if (success) {
        close()
        list.refresh()
        setNotice(label + " " + t("purchasepages.deletionCompleted"))
      }
    } finally { mutation.current = false; setBusy(false) }
  }

  const value = detail.value
  const locked = busy || remove.pending
  const dialog = selected || editor === 'create'
  const title = label + (editor === 'create' ? " " + t("purchasepages.register") : editor ? " " + t("comments.edit") : " " + t("billingpanels.details"))
  const deleteAction = canEdit && selected && <Button danger disabled={locked} onClick={deleteSelected}>
    <Icon name="trash" size={16} />{label}{" " + t("ownerboardpage.delete")}</Button>
  const feedback = <>
    {notice && <StatusMessage kind="success">{notice}</StatusMessage>}
    {!canEdit && <StatusMessage>{t("purchasepages.readOnlyAccessChangesRequireAValidSubscriptionAnd")}</StatusMessage>}
  </>
  const controls = {
    disabled: locked || !canEdit, onSave: save, isMutationPending, deleteAction,
    onCancel: () => { if (editor === 'edit') { setEditor(undefined); remove.clearError() } else close() },
  }
  /** 선택지 재조회 중에는 폼을 유지해 실패한 요청의 입력값을 보존한다. */
  function orderFields(order) {
    const unavailable = items.pending || suppliers.pending || Boolean(items.error || suppliers.error)
    return <>
      <ChoiceStatus label={t("headernotifications.item")} choices={items} />
      {canEdit && <ChoiceStatus label={t("layoutnavigation.supplier")} choices={suppliers} />}
      {canChangePurchase(account) && items.data && suppliers.data &&
        <OrderForm {...controls} order={order} storeId={storeId} suppliers={suppliers.data} items={items.data}
          disabled={controls.disabled || unavailable || (!order && Boolean(dialog))} />}
    </>
  }

  return <>
    {orders ? <EntryLayout title={t("layoutnavigation.purchaseOrders")} history={
      <OrderHistory list={list} items={apiOptions(items.data ?? [], knownItems)} locked={locked}
        onSearch={list.setFilters} selected={selected} onSelect={select} />
    }>
      <EntryCard title={t("layoutnavigation.purchaseOrders")} icon="cart" tools={<div className="ml-auto flex flex-wrap items-center gap-x-2">
        <a className="purchase-link" href={routes.storeRecommendations(storeId)}>
          <Icon name="spark" size={16} />{t("layoutnavigation.orderRecommendations")}</a>
        <a className="purchase-link" href={routes.suppliers}><Icon name="truck" size={16} />{t("layoutnavigation.supplierManagement")}</a>
      </div>}>
        {!dialog && feedback}
        {orderFields()}
      </EntryCard>
    </EntryLayout> : <section className="space-y-4">
      <header className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="page-title">{t("layoutnavigation.supplier")}</h1>
        {canEdit && <Button aria-haspopup="dialog" className="supplier-create" disabled={locked}
          onClick={() => { close(); setEditor('create') }}><Icon name="plus" size={16} />{t("purchaseforms.addSupplier")}</Button>}
      </header>
      {!dialog && feedback}
      <SupplierList list={list} onSelect={select} canEdit={canEdit} locked={locked} />
    </section>}

    {dialog && <DetailDialog title={title} icon={<Icon name={orders ? 'cart' : 'truck'} />}
      busy={locked} onClose={() => { if (!mutation.current) close() }}
      focusSelector={editor && !orders && !detail.pending ? 'input[name="name"]' : 'h2'}
      fallbackSelector={orders ? '.entry-filters summary' : '.supplier-create, .supplier-info'}>
      <div className="grid min-w-0 gap-3">
        {feedback}
        {detail.pending && <StatusMessage kind="loading">{t("purchasepages.loadingDetails")}</StatusMessage>}
        {detail.error && <><FormError error={detail.error} />
          <Button secondary onClick={() => setDetailRevision(current => current + 1)}>{t("salehistory.reloadDetails")}</Button></>}
        {editor && (editor === 'create' || value) && (orders ? orderFields(value)
          : <SupplierForm {...controls} supplier={value} />)}
        {!editor && value && <PurchaseDetail value={value} orders={orders} label={label} canEdit={canEdit}
          locked={locked} onEdit={edit} deleteAction={deleteAction} />}
        <FormError error={remove.error} />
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
