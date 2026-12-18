import { useEffect, useMemo, useState, useSyncExternalStore } from 'react'
import { getItem, listItems } from '../../api/inventoryApi.js'
import { loadChoices } from '../../api/purchaseApi.js'
import { requestRecommendation } from '../../api/recommendationApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { koreaBusinessDate } from '../stores/recommendationSettingsState.js'
import { createRecommendationCatalog } from './recommendationCatalog.js'
import { createRecommendationRequest } from './recommendationRequest.js'
import { RecommendationResult } from './RecommendationResult.jsx'
import { HistoryItemSearch, itemLabel } from './HistoryItemSearch.jsx'
import { OrderTrend } from './OrderTrend.jsx'

/** 점주 전용 페이지는 계정·점포가 달라지면 입력과 모든 요청 수명을 새로 시작한다. */
export function RecommendationsPage(props) {
  if (props.account?.role !== 'OWNER') return <AccessErrorPage error={{ code: 'ACCESS_DENIED' }} account={props.account} />
  return <Recommendations key={`${props.account.accountId}:${props.storeId}`} {...props} />
}

function Recommendations({ account, storeId }) {
  const catalog = useMemo(() => createRecommendationCatalog(() => loadChoices(query => listItems(storeId, query)), itemId => getItem(storeId, itemId)), [storeId])
  const items = useSyncExternalStore(catalog.subscribe, catalog.getSnapshot, catalog.getSnapshot)
  useEffect(() => { void catalog.load(); return catalog.cancel }, [catalog])
  const request = useMemo(() => createRecommendationRequest(storeId, requestRecommendation), [storeId])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  useEffect(() => () => request.cancel(), [request])
  const selected = items.data?.find(item => String(item.id) === state.fields.itemId)
  const allowed = account.ownerContext?.entitlementState === 'ACTIVE' && !state.denied
  const accessError = state.denied ?? (allowed ? null : { code: 'ENTITLEMENT_REQUIRED' })
  const catalogDenied = ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(items.error?.code)
  async function refreshCatalog() {
    const data = await catalog.load()
    const itemId = request.getSnapshot().fields.itemId
    if (data && itemId && !data.some(item => String(item.id) === itemId)) request.removeUnavailable(itemId)
  }
  useEffect(() => {
    if (state.data) {
      const item = catalog.getSnapshot().data?.find(item => String(item.id) === String(state.data.itemId))
      if (item && item.baseUnit !== state.data.unit) void catalog.refreshItem(String(item.id))
    }
  }, [state.data, catalog])
  useEffect(() => {
    if (state.error?.status === 404 || state.error?.code === 'RESOURCE_NOT_FOUND') void refreshCatalog()
  }, [state.error, catalog, request])
  const catalogBusy = items.refreshing || items.itemPending
  function change(event) { if (!catalogBusy) request.change(event.target.name, event.target.value) }
  return <section className="min-w-0 space-y-6">
    <div><h1 className="page-title">발주 추천</h1><p className="mt-2 text-sm text-[#5d6f62]">다음 달 수요 계획과 예정 입고일부터 필요한 추가 발주량을 확인합니다.</p></div>
    {accessError && <AccessErrorPage error={accessError} account={account} />}
    <form className="panel min-w-0 space-y-4" aria-label="추천 요청" onSubmit={event => { event.preventDefault(); if (allowed && selected && !catalog.getSnapshot().refreshing && !catalog.getSnapshot().itemPending && !catalog.getSnapshot().error) void request.run() }}>
      <h2 className="text-xl font-bold">추천 요청</h2>
      {items.pending && <StatusMessage>품목을 불러오는 중입니다.</StatusMessage>}
      {items.error && <><FormError error={items.error} />
        {catalogDenied && <AccessErrorPage error={items.error} account={account} />}<Button secondary disabled={catalogBusy} onClick={() => { void refreshCatalog() }}>품목 다시 불러오기</Button></>}
      {items.itemPending && <StatusMessage>최신 품목 정보를 확인하고 있습니다.</StatusMessage>}
      {items.itemError && <><StatusMessage>최신 품목 정보를 확인하지 못했습니다. 추천 결과는 유지됩니다.</StatusMessage><FormError error={items.itemError} />
        {['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(items.itemError.code) && <AccessErrorPage error={items.itemError} account={account} />}
        <Button secondary onClick={() => { void catalog.refreshItem(items.itemId) }}>품목 정보 다시 불러오기</Button></>}
      {state.notice && <StatusMessage>{state.notice}</StatusMessage>}
      {items.data?.length === 0 && <p>등록된 품목이 없습니다. <a className="underline" href={`/stores/${storeId}/items`}>품목 등록하기</a></p>}
      <div className="grid min-w-0 gap-4 sm:grid-cols-2">
        <label className="grid min-w-0 gap-1 text-sm font-semibold">추천 품목
          <select className="w-full min-w-0 rounded-lg border border-[#c9d6cb] bg-white p-2.5" name="itemId" required value={selected ? state.fields.itemId : ''}
            disabled={state.pending || catalogBusy || !items.data?.length} onChange={change} aria-invalid={Boolean(state.error?.fields?.itemId)}>
            <option value="">품목을 선택해 주세요</option>{items.data?.map(item => <option key={item.id} value={item.id}>{item.name} · {item.baseUnit}</option>)}
          </select>{state.error?.fields?.itemId && <span className="text-red-700">{state.error.fields.itemId}</span>}
        </label>
        <TextField label="예정 입고일 (한국)" name="expectedReceiptOn" type="date" required min={koreaBusinessDate()} value={state.fields.expectedReceiptOn} disabled={state.pending || catalogBusy} onChange={change} error={state.error?.fields?.expectedReceiptOn} />
      </div>
      {selected && <p className="break-all text-sm">{selected.name} · 기준 단위 {selected.baseUnit}</p>}
      <p className="text-sm text-[#5d6f62]">예정 입고일은 오늘부터 선택할 수 있습니다. 추천 요청은 실제 발주나 재고를 변경하지 않습니다.</p>
      {!state.denied && <FormError error={state.error} />}
      {state.pending && <StatusMessage>추천 결과를 산정하는 중입니다. 요청이 끝날 때까지 품목과 입고일 변경이 제한됩니다.</StatusMessage>}
      <Button type="submit" disabled={!allowed || !selected || state.pending || catalogBusy || Boolean(items.error)}>{state.pending ? '추천 요청 중…' : '발주 추천 받기'}</Button>
    </form>
    {state.data ? <RecommendationResult result={state.data} itemName={selected?.name} />
      : !state.pending && !state.error && <StatusMessage>품목과 예정 입고일을 선택한 뒤 추천을 요청해 주세요.</StatusMessage>}
    <section className="panel min-w-0 space-y-3" aria-label="월별 실제 발주량"><h2 className="text-xl font-bold">월별 실제 발주량</h2>
      <TrendSelection key={selected?.id ?? ''} storeId={storeId} selected={selected} result={state.data} />
      <a className="text-sm underline" href={`/stores/${storeId}/orders`}>실제 발주 기록 보기</a>
    </section>
    <section className="panel min-w-0 space-y-3" aria-label="추천 이력"><h2 className="text-xl font-bold">추천 이력</h2>
      <a className="font-semibold underline" href={`/stores/${storeId}/recommendations/history`}>이전 추천과 산정 당시 계산 근거 보기</a>
    </section>
  </section>
}

/** 추천 품목을 기본으로 표시하되 삭제 품목 조회는 신규 추천 요청과 분리한다. */
function TrendSelection({ storeId, selected, result }) {
  const [open, setOpen] = useState(false)
  const [choice, setChoice] = useState(null)
  const item = choice ? { id: choice.itemId, name: itemLabel(choice) } : selected
  return <>
    <Button secondary aria-expanded={open} onClick={() => setOpen(!open)}>
      {open ? '품목 검색 닫기' : '발주 추세 품목 검색 (삭제 품목 포함)'}
    </Button>
    {open && <HistoryItemSearch storeId={storeId} purpose="TREND" value={choice} onSelect={setChoice} />}
    {item ? <OrderTrend storeId={storeId} item={item}
      result={String(item.id) === String(selected?.id) ? result : null} />
      : <p>추천 품목을 선택하거나 발주 추세를 조회할 품목을 검색해 주세요.</p>}
  </>
}
