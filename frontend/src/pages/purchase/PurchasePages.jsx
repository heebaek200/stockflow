import { useCallback, useEffect, useRef, useState } from 'react'
import * as api from '../../api/purchaseApi.js'
import { listItems } from '../../api/inventoryApi.js'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { OrderForm, PurchaseSelect, SupplierForm } from './PurchaseForms.jsx'
import { canChangePurchase, invalid, validDate } from './purchaseForm.js'
import { usePurchaseList } from './usePurchaseList.js'
import {isMaxPage} from "../../utils/pagination.js";

const emptyFilters = {}
export function SuppliersPage(props) { return <PurchasePage {...props} /> }
export function OrdersPage(props) { return <PurchasePage key={props.storeId} {...props} orders /> }

/** 거래처와 발주의 목록·상세·편집 생명주기를 같은 규칙으로 유지한다. */
function PurchasePage({ account, storeId, orders = false }) {
  const label = orders ? '발주' : '거래처'
  const [filters, setFilters] = useState(emptyFilters)
  const load = useCallback(query => orders ? api.listOrders(storeId, query) : api.listSuppliers(query), [orders, storeId])
  const list = usePurchaseList(load, filters)
  const [selected, setSelected] = useState()
  const [detail, setDetail] = useState({})
  const [detailRevision, setDetailRevision] = useState(0)
  const [editor, setEditor] = useState()
  const [busy, setBusy] = useState(false)
  const mutation = useRef(false)
  const isMutationPending = () => mutation.current
  const [writeDenied, setWriteDenied] = useState(false)
  const [choices, setChoices] = useState({})
  const [choiceRevision, setChoiceRevision] = useState(0)
  const [knownItems, setKnownItems] = useState([])
  const remove = useRequestState()
  const canEdit = canChangePurchase(account) && !writeDenied

  useEffect(() => {
    if (!orders || account?.role !== 'OWNER') return
    let active = true
    const controller = new AbortController()
    setChoices(current => ({ ...current, pending: true, error: undefined }))
    Promise.all([api.loadChoices(api.listSuppliers, { signal: controller.signal }), api.loadChoices(query => listItems(storeId, query), { signal: controller.signal }), ])
      .then(([suppliers, items]) => { if (active) setChoices({ suppliers, items, pending: false }) })
      .catch(error => { if (active) setChoices(current => ({ ...current, pending: false, error })) })
    return () => {
      active = false
      controller.abort()
    }
  }, [orders, storeId, account?.role, choiceRevision])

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

  function close() { setSelected(undefined); setDetail({}); setEditor(undefined); remove.clearError() }
  function select(id) { if (String(id) === selected) return; close(); setSelected(String(id)) }
  async function save(values) {
    if (mutation.current || !canEdit) return
    mutation.current = true
    setBusy(true)
    try {
      const value = orders
        ? editor === 'create' ? await api.createOrder(storeId, values) : await api.updateOrder(storeId, selected, values)
        : editor === 'create' ? await api.createSupplier(values) : await api.updateSupplier(selected, values)
      if (editor === 'create') list.setPage(0)
      setSelected(String(value.id)); setDetail({ value }); setEditor(undefined); list.refresh()
      if (orders) setChoiceRevision(value => value + 1)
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
    if (!canEdit || busy || !window.confirm(orders ? '이 발주 기록을 삭제하시겠습니까? 현재고와 실입고는 변경되지 않습니다.' : '이 거래처를 삭제하시겠습니까? 과거 발주의 참조는 보존됩니다.')) return
    if (mutation.current) return
    mutation.current = true
    setBusy(true)
    try {
    const success = await remove.run(async () => {
      try { await (orders ? api.deleteOrder(storeId, selected) : api.deleteSupplier(selected)); return true }
      catch (error) { if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(error.code)) setWriteDenied(true); throw error }
    })
    if (success) { close(); list.refresh() }
    } finally { mutation.current = false; setBusy(false) }
  }
  if (account?.role !== 'OWNER') return <AccessErrorPage error={{ code: 'ACCESS_DENIED' }} account={account} />
  const value = detail.value
  const locked = busy || remove.pending
  return <section className="space-y-5">
    <h1 className="page-title">{orders ? '발주 기록' : '거래처'}</h1>
    {orders && <p>발주는 외부에 주문한 내역입니다. 실제 받은 수량은 실입고에서 별도로 기록합니다.</p>}
    {!canEdit && <StatusMessage>현재 조회만 가능합니다. 기록 변경에는 유효한 이용권과 점주 권한이 필요합니다.</StatusMessage>}
    {orders && <a className="font-semibold text-[#204d35] underline" href="/suppliers">거래처 관리</a>}
    {canEdit && <Button disabled={locked} onClick={() => { close(); setEditor('create'); if (orders) setChoiceRevision(value => value + 1) }}>{label} 등록</Button>}
    {orders && <OrderFilters items={apiOptions(choices.items ?? [], knownItems)} onApply={next => { setFilters(next); list.setPage(0) }} disabled={locked} />}
    {orders && choices.error && <><FormError error={choices.error} /><Button secondary onClick={() => setChoiceRevision(value => value + 1)}>선택지 다시 조회</Button></>}
    {editor && orders && choices.pending && <StatusMessage>활성 거래처·품목을 확인하는 중입니다.</StatusMessage>}
    {editor && (!orders || choices.items) && (editor === 'create' || value) && (orders
      ? <OrderForm key={`${editor}:${editor === 'edit' ? selected : ''}`} order={editor === 'edit' ? value : undefined}
          suppliers={choices.suppliers} items={choices.items} disabled={locked || !canEdit || Boolean(choices.error) || choices.pending}
          onSave={save} isMutationPending={isMutationPending} onCancel={() => setEditor(undefined)} />
      : <SupplierForm key={`${editor}:${selected ?? ''}`} supplier={editor === 'edit' ? value : undefined}
          disabled={locked || !canEdit} onSave={save} isMutationPending={isMutationPending} onCancel={() => setEditor(undefined)} />)}
    <section className="panel"><h2 className="text-xl font-bold">{label} {orders ? '이력' : '목록'}</h2>
      {list.pending && <StatusMessage>목록을 불러오는 중입니다.</StatusMessage>}
      <FormError error={list.error} />
      {list.error && <Button secondary onClick={list.refresh}>다시 조회</Button>}
      {list.result && <>
        {!list.result.items.length && <StatusMessage>{orders ? '조건에 맞는 발주 기록이 없습니다.' : '등록된 활성 거래처가 없습니다.'}</StatusMessage>}
        {!!list.result.items.length && <div className="overflow-x-auto"><table className="w-full text-left text-sm"><thead><tr>
          <th scope="col">{orders ? '발주일' : '이름'}</th><th scope="col">{orders ? '거래처' : '연락처'}</th>{orders && <th scope="col">품목별 수량</th>}
        </tr></thead><tbody>{list.result.items.map(row => <tr key={row.id} className="border-t border-[#dce4dc]">
          <td className="py-3"><button className="font-semibold text-[#204d35] underline" disabled={locked || list.pending} onClick={() => select(row.id)}>{orders ? row.orderedOn : row.name}</button></td>
          <td>{orders ? row.supplierName : row.contact ?? '미등록'}</td>
          {orders && <td>{row.items.map(item => `${item.itemName} ${item.quantity} ${item.baseUnit ?? '단위 확인 불가'}`).join(', ')}</td>}
        </tr>)}</tbody></table></div>}
        <nav aria-label={`${label} 목록 페이지`} className="flex items-center gap-3">
          <Button secondary disabled={locked || list.pending || list.page === 0} onClick={() => list.setPage(list.page - 1)}>이전</Button>
          <span>{list.page + 1} 페이지 · 총 {String(list.result.totalElements)}건</span>
          <Button secondary disabled={locked || list.pending || isMaxPage(list.page) || BigInt(list.result.totalElements) <= BigInt((list.page + 1) * 20)} onClick={() => list.setPage(list.page + 1)}>다음</Button>
        </nav>
      </>}
    </section>
    {detail.pending && <StatusMessage>상세를 불러오는 중입니다.</StatusMessage>}
    <FormError error={detail.error} />
    {detail.error && <Button secondary disabled={locked} onClick={() => setDetailRevision(value => value + 1)}>상세 다시 조회</Button>}
    {value && <section className="panel"><h2 className="text-xl font-bold">{label} 상세</h2>
      {orders ? <><p>발주일: {value.orderedOn}</p><p>거래처: {value.supplierName}</p>
        <ul>{value.items.map(item => <li key={item.itemId}>{item.itemName} · {String(item.quantity)} {item.baseUnit ?? '단위 확인 불가'}</li>)}</ul></>
        : <><p>이름: {value.name}</p><p>연락처: {value.contact ?? '미등록'}</p></>}
      {canEdit && <div className="flex gap-3"><Button secondary disabled={locked} onClick={() => { setEditor('edit'); if (orders) setChoiceRevision(value => value + 1) }}>{label} 수정</Button>
        <Button secondary disabled={locked} onClick={deleteSelected}>{label} 삭제</Button></div>}
      <FormError error={remove.error} />
    </section>}
  </section>
}

function apiOptions(active, known) {
  const merged = new Map(known.map(row => [String(row.id), row]))
  active.forEach(row => merged.set(String(row.id), row))
  return [...merged.values()]
}
function OrderFilters({ items, onApply, disabled }) {
  const [values, setValues] = useState({ fromDate: '', toDate: '', itemId: '' })
  const request = useRequestState()
  function change(event) { setValues({ ...values, [event.target.name]: event.target.value }); request.clearError() }
  function submit(event) {
    event.preventDefault()
    void request.run(() => {
      const errors = {}
      for (const field of ['fromDate', 'toDate']) if (values[field] && !validDate(values[field])) errors[field] = '올바른 날짜를 입력해 주세요.'
      if (values.fromDate && values.toDate && values.fromDate > values.toDate) errors.fromDate = '시작일은 종료일보다 늦을 수 없습니다.'
      if (Object.keys(errors).length) invalid(errors)
      onApply({ ...values })
    })
  }
  return <form className="panel" onSubmit={submit} noValidate><h2 className="text-xl font-bold">발주 이력 조회 조건</h2>
    <fieldset disabled={disabled} className="grid gap-3 sm:grid-cols-2">
      <TextField label="기간 시작" type="date" name="fromDate" value={values.fromDate} onChange={change} error={request.error?.fields?.fromDate} />
      <TextField label="기간 끝" type="date" name="toDate" value={values.toDate} onChange={change} error={request.error?.fields?.toDate} />
      <PurchaseSelect label="조회 품목" name="itemId" options={items} value={values.itemId} onChange={change} />
      <Button type="submit">조회</Button>
    </fieldset><FormError error={request.error} />
  </form>
}
