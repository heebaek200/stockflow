import { useEffect, useMemo, useState, useSyncExternalStore } from 'react'
import { getItem, listItems } from '../../api/inventoryApi.js'
import { loadChoices } from '../../api/purchaseApi.js'
import { routes } from '../../app/routes.js'
import { getReorderSettings } from '../../api/recommendationSettingsApi.js'
import { Icon } from '../../components/ui/Icon.jsx'
import { EntryCard, EntryLayout } from '../inventory/EntryLayout.jsx'
import { ItemGlyph } from '../items/ItemGlyph.jsx'
import { formatAmount, unitLabels } from '../items/itemDisplay.js'
import { useSettingsResource } from '../stores/useSettingsResource.js'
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
import { createRecommendationTransfer } from '../purchase/purchaseForm.js'
import { saveRecommendationTransfer } from '../purchase/recommendationTransfer.js'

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

  function submit(event) {
    event.preventDefault()
    const latest = catalog.getSnapshot()
    if (allowed && selected && !latest.refreshing && !latest.itemPending && !latest.error) void request.run()
  }

  const settings = routes.storeSettings(storeId) + '#reorder-settings'
  return <>
    <EntryLayout title="발주 추천" history={
      <EntryCard heading="추천 결과" icon="spark" tools={<a className="purchase-link" href={routes.storeRecommendationHistory(storeId)}>
        <Icon name="list" size={16} />추천 이력</a>}>
        {state.data ? <>
          <RecommendationResult result={state.data} itemName={selected?.name} />
          <RecommendationOrderAction result={state.data} storeId={storeId} accountId={account.accountId}
            disabled={!allowed || catalogBusy || Boolean(items.error)} />
        </>
          : <div className="recommendation-empty">
            <span className="item-glyph"><Icon name="spark" size={26} /></span>
            {state.pending ? <StatusMessage kind="loading">추천 결과를 산정하는 중입니다.</StatusMessage>
              : <><h3>{state.error || accessError ? '추천 결과를 불러오지 못했습니다.' : '권장 추가 발주량'}</h3>
                <p>{accessError ? '추천 요청 권한을 확인해 주세요.' : state.error ? '발주 조건과 오류 내용을 확인해 주세요.'
                  : '품목과 예정 입고일을 선택하면 권장 수량과 다음 달 수요 계획을 확인할 수 있습니다.'}</p></>}
          </div>}
      </EntryCard>
    }>
      <EntryCard heading="발주 조건" icon="cart" tools={<a className="purchase-link" href={settings}>
        <Icon name="settings" size={16} />추천 설정</a>}>
        {accessError && <AccessErrorPage error={accessError} account={account} />}
        <form className="entry-form" aria-label="추천 요청" onSubmit={submit}>
          {items.pending && <StatusMessage kind="loading">품목을 불러오는 중입니다.</StatusMessage>}
          {items.error && <><FormError error={items.error} />
            {catalogDenied && <AccessErrorPage error={items.error} account={account} />}<Button secondary disabled={catalogBusy} onClick={() => { void refreshCatalog() }}>품목 다시 불러오기</Button></>}
          {items.itemPending && <StatusMessage kind="loading">최신 품목 정보를 확인하고 있습니다.</StatusMessage>}
          {items.itemError && <><StatusMessage warning>최신 품목 정보를 확인하지 못했습니다. 추천 결과는 유지됩니다.</StatusMessage><FormError error={items.itemError} />
            {['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(items.itemError.code) && <AccessErrorPage error={items.itemError} account={account} />}
            <Button secondary onClick={() => { void catalog.refreshItem(items.itemId) }}>품목 정보 다시 불러오기</Button></>}
          {state.notice && <StatusMessage>{state.notice}</StatusMessage>}
          {items.data?.length === 0 && <p>등록된 품목이 없습니다. <a className="underline" href={`/stores/${storeId}/items`}>품목 등록하기</a></p>}
          <label className="grid min-w-0 gap-1 text-sm font-semibold">추천 품목
            <select className="field" name="itemId" required value={selected ? state.fields.itemId : ''}
              disabled={state.pending || catalogBusy || !items.data?.length} onChange={change} aria-invalid={Boolean(state.error?.fields?.itemId)}>
              <option value="">품목을 선택해 주세요</option>
              {items.data?.map(item => <option key={item.id} value={item.id}>{item.name} · {unitLabels[item.baseUnit] ?? item.baseUnit}</option>)}
            </select>
            {state.error?.fields?.itemId && <span className="text-danger">{state.error.fields.itemId}</span>}
          </label>
          <TextField label="예정 입고일 (한국)" name="expectedReceiptOn" type="date" required min={koreaBusinessDate()}
            value={state.fields.expectedReceiptOn} disabled={state.pending || catalogBusy} onChange={change}
            error={state.error?.fields?.expectedReceiptOn} />
          {selected && allowed && <ConditionPreview key={selected.id} storeId={storeId} item={selected} result={state.data} />}
          <p className="text-[13px] leading-relaxed text-muted">예정 입고일은 오늘부터 선택할 수 있습니다. 추천 요청은 실제 발주나 재고를 변경하지 않습니다.</p>
          {!state.denied && <FormError error={state.error} />}
          <Button type="submit" disabled={!allowed || !selected || state.pending || catalogBusy || Boolean(items.error)}>
            <Icon name="spark" size={17} />{state.pending ? '추천 요청 중…' : '발주 추천 받기'}
          </Button>
        </form>
      </EntryCard>
    </EntryLayout>
    <EntryCard heading="월별 실제 발주량" icon="trend" tools={<a className="purchase-link" href={`/stores/${storeId}/orders`}>
      <Icon name="cart" size={16} />발주 기록 보기</a>}>
      <TrendSelection key={selected?.id ?? ''} storeId={storeId} selected={selected} result={state.data} />
    </EntryCard>
  </>
}

/** 추천 이력에는 이동 버튼이 표시되지 않도록 현재 산출한 결과에서만 같은 점포의 발주 화면으로 연결한다. */
function RecommendationOrderAction({ result, storeId, accountId, disabled }) {
  const [error, setError] = useState('')
  const recommendation = createRecommendationTransfer(result, storeId, accountId)

  if (!recommendation) return null

  function moveToOrder() {
    try {
      const token = saveRecommendationTransfer(recommendation)
      location.assign(`/stores/${storeId}/orders#recommendation=${token}`)
    } catch {
      setError('추천 정보를 전달할 수 없습니다. 브라우저 저장소 설정을 확인해 주세요.')
    }
  }

  return <div className="grid gap-2">
    <Button disabled={disabled} onClick={moveToOrder}>
      <Icon name="cart" size={16} />발주 등록으로 이동
    </Button>
    {error && <StatusMessage error>{error}</StatusMessage>}
  </div>
}

const percent = new Intl.NumberFormat('ko-KR', { style: 'percent', maximumFractionDigits: 2 })

/** 발주 조건은 조회 전에는 품목 설정, 산정 후에는 실제 계산에 쓰인 값으로 보여 준다. */
function ConditionPreview({ storeId, item, result }) {
  const resource = useSettingsResource(signal => getReorderSettings(storeId, item.id, { signal }), `${storeId}:${item.id}`)
  const settings = result?.calculation?.settings ?? resource.data
  const unit = result?.unit ?? item.baseUnit
  return <section className="condition-preview" aria-label="발주 기준">
    <div className="flex flex-wrap items-center gap-2">
      <ItemGlyph name={item.name} />
      <strong className="min-w-0 flex-1">{item.name}</strong>
      <span className="text-xs text-muted">기준 단위 {unitLabels[unit] ?? unit}</span>
    </div>
    {settings ? <>
      <dl className="recommendation-facts">
        <div><dt>커버 기간</dt><dd>{settings.coverageDays}일</dd></div>
        <div><dt>안전재고 비율</dt><dd>{percent.format(settings.safetyStockRate)}</dd></div>
        <div><dt>최소 주문 수량</dt><dd>{formatAmount(settings.minimumOrderQuantity, unit)}</dd></div>
        <div><dt>발주 단위</dt><dd>{formatAmount(settings.orderMultiple, unit)}</dd></div>
      </dl>
      <p className="text-xs text-muted">{result?.calculation ? '이번 산정에 적용된 설정입니다.' : '저장된 설정이 없으면 기본값이 적용됩니다.'}</p>
    </> : resource.loadError ? <>
      <FormError error={resource.loadError} />
      <Button secondary onClick={resource.retry}>발주 기준 다시 조회</Button>
    </> : <StatusMessage kind="loading">발주 기준을 불러오는 중입니다.</StatusMessage>}
  </section>
}

/** 추천 품목을 기본으로 표시하되 삭제 품목 조회는 신규 추천 요청과 분리한다. */
function TrendSelection({ storeId, selected, result }) {
  const [open, setOpen] = useState(false)
  const [choice, setChoice] = useState(null)
  const item = choice ? { id: choice.itemId, name: itemLabel(choice) } : selected
  return <>
    <Button className="justify-self-start" secondary aria-expanded={open} onClick={() => setOpen(!open)}>
      {open ? '품목 검색 닫기' : '발주 추세 품목 검색 (삭제 품목 포함)'}
    </Button>
    {open && <HistoryItemSearch storeId={storeId} purpose="TREND" value={choice} onSelect={setChoice} />}
    {item ? <OrderTrend storeId={storeId} item={item}
      result={String(item.id) === String(selected?.id) ? result : null} />
      : <p>추천 품목을 선택하거나 발주 추세를 조회할 품목을 검색해 주세요.</p>}
  </>
}
