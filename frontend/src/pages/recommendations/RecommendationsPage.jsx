import { localizedNumberFormat } from "../../i18n/format.js"
import { t } from '../../i18n/index.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'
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
    <EntryLayout title={t("layoutnavigation.orderRecommendations")} history={
      <EntryCard heading={t("recommendationspage.recommendationResult")} icon="spark" tools={<a className="purchase-link" href={routes.storeRecommendationHistory(storeId)}>
        <Icon name="list" size={16} />{t("layoutnavigation.recommendationHistory")}</a>}>
        {state.data ? <RecommendationResult result={state.data} itemName={selected?.name} />
          : <div className="recommendation-empty">
            <span className="item-glyph"><Icon name="spark" size={26} /></span>
            {state.pending ? <StatusMessage kind="loading">{t("recommendationspage.calculatingRecommendations")}</StatusMessage>
              : <><h3>{state.error || accessError ? t("recommendationspage.unableToLoadRecommendationResults") : t("ordertrend.recommendedAdditionalOrder")}</h3>
                <p>{accessError ? t("recommendationspage.checkRecommendationRequestPermissions") : state.error ? t("recommendationspage.checkOrderConditionsAndErrorDetails")
                  : t("recommendationspage.selectAnItemAndPlannedReceiptDateToSee")}</p></>}
          </div>}
      </EntryCard>
    }>
      <EntryCard heading={t("recommendationspage.orderConditions")} icon="cart" tools={<a className="purchase-link" href={settings}>
        <Icon name="settings" size={16} />{t("recommendationspage.recommendationSettings")}</a>}>
        {accessError && <AccessErrorPage error={accessError} account={account} />}
        <form className="entry-form" aria-label={t("recommendationspage.requestRecommendation")} onSubmit={submit}>
          {items.pending && <StatusMessage kind="loading">{t("stockdeductionpage.loadingItems")}</StatusMessage>}
          {items.error && <><FormError error={items.error} />
            {catalogDenied && <AccessErrorPage error={items.error} account={account} />}<Button secondary disabled={catalogBusy} onClick={() => { void refreshCatalog() }}>{t("historyitemsearch.reloadItemData")}</Button></>}
          {items.itemPending && <StatusMessage kind="loading">{t("recommendationspage.checkingLatestItemInformation")}</StatusMessage>}
          {items.itemError && <><StatusMessage warning>{t("recommendationspage.unableToVerifyLatestItemInformationRecommendationResultsAre")}</StatusMessage><FormError error={items.itemError} />
            {['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(items.itemError.code) && <AccessErrorPage error={items.itemError} account={account} />}
            <Button secondary onClick={() => { void catalog.refreshItem(items.itemId) }}>{t("recommendationspage.reloadItemInformation")}</Button></>}
          {state.notice && <StatusMessage>{state.notice}</StatusMessage>}
          {items.data?.length === 0 && <p>{t("recommendationspage.noItemsRegistered") + " "}<a className="underline" href={`/stores/${storeId}/items`}>{t("purchaseforms.registerItem")}</a></p>}
          <label className="grid min-w-0 gap-1 text-sm font-semibold">{t("recommendationspage.recommendationItem")}<select className="field" name="itemId" required value={selected ? state.fields.itemId : ''}
              disabled={state.pending || catalogBusy || !items.data?.length} onChange={change} aria-invalid={Boolean(state.error?.fields?.itemId)}>
              <option value="">{t("stocktakespage.selectAnItem")}</option>
              {items.data?.map(item => <option key={item.id} value={item.id}><TranslatedItemName item={item} option /> · {unitLabels[item.baseUnit] ?? item.baseUnit}</option>)}
            </select>
            {state.error?.fields?.itemId && <span className="text-danger">{state.error.fields.itemId}</span>}
          </label>
          <TextField label={t("recommendationspage.plannedReceiptDateKorea")} name="expectedReceiptOn" type="date" required min={koreaBusinessDate()}
            value={state.fields.expectedReceiptOn} disabled={state.pending || catalogBusy} onChange={change}
            error={state.error?.fields?.expectedReceiptOn} />
          {selected && allowed && <ConditionPreview key={selected.id} storeId={storeId} item={selected} result={state.data} />}
          <p className="text-[13px] leading-relaxed text-muted">{t("recommendationspage.chooseAReceiptDateFromTodayOnwardRecommendationRequests")}</p>
          {!state.denied && <FormError error={state.error} />}
          <Button type="submit" disabled={!allowed || !selected || state.pending || catalogBusy || Boolean(items.error)}>
            <Icon name="spark" size={17} />{state.pending ? t("recommendationspage.requestingRecommendation") : t("recommendationspage.getOrderRecommendation")}
          </Button>
        </form>
      </EntryCard>
    </EntryLayout>
    <EntryCard heading={t("recommendationspage.monthlyActualOrders")} icon="trend" tools={<a className="purchase-link" href={`/stores/${storeId}/orders`}>
      <Icon name="cart" size={16} />{t("recommendationspage.viewOrderRecords")}</a>}>
      <TrendSelection key={selected?.id ?? ''} storeId={storeId} selected={selected} result={state.data} />
    </EntryCard>
  </>
}

const percent = localizedNumberFormat({ style: 'percent', maximumFractionDigits: 2 })

/** 발주 조건은 조회 전에는 품목 설정, 산정 후에는 실제 계산에 쓰인 값으로 보여 준다. */
function ConditionPreview({ storeId, item, result }) {
  const resource = useSettingsResource(signal => getReorderSettings(storeId, item.id, { signal }), `${storeId}:${item.id}`)
  const settings = result?.calculation?.settings ?? resource.data
  const unit = result?.unit ?? item.baseUnit
  return <section className="condition-preview" aria-label={t("recommendationspage.orderRules")}>
    <div className="flex flex-wrap items-center gap-2">
      <ItemGlyph name={item.name} />
      <strong className="min-w-0 flex-1"><TranslatedItemName item={item} /></strong>
      <span className="text-xs text-muted">{t("itemeditorform.baseUnit") + " "}{unitLabels[unit] ?? unit}</span>
    </div>
    {settings ? <>
      <dl className="recommendation-facts">
        <div><dt>{t("recommendationresult.coveragePeriod")}</dt><dd>{settings.coverageDays}{t("paymentsmoketest.days")}</dd></div>
        <div><dt>{t("recommendationspage.safetyStockRatio")}</dt><dd>{percent.format(settings.safetyStockRate)}</dd></div>
        <div><dt>{t("recommendationresult.minimumOrderQuantity")}</dt><dd>{formatAmount(settings.minimumOrderQuantity, unit)}</dd></div>
        <div><dt>{t("recommendationresult.orderMultiple")}</dt><dd>{formatAmount(settings.orderMultiple, unit)}</dd></div>
      </dl>
      <p className="text-xs text-muted">{result?.calculation ? t("recommendationspage.settingsAppliedToThisCalculation") : t("recommendationspage.defaultsApplyWhenNoSettingsAreSaved")}</p>
    </> : resource.loadError ? <>
      <FormError error={resource.loadError} />
      <Button secondary onClick={resource.retry}>{t("recommendationspage.reloadOrderRules")}</Button>
    </> : <StatusMessage kind="loading">{t("recommendationspage.loadingOrderRules")}</StatusMessage>}
  </section>
}

/** 추천 품목을 기본으로 표시하되 삭제 품목 조회는 신규 추천 요청과 분리한다. */
function TrendSelection({ storeId, selected, result }) {
  const [open, setOpen] = useState(false)
  const [choice, setChoice] = useState(null)
  const item = choice ? { id: choice.itemId, name: itemLabel(choice) } : selected
  return <>
    <Button className="justify-self-start" secondary aria-expanded={open} onClick={() => setOpen(!open)}>
      {open ? t("recommendationspage.closeItemSearch") : t("recommendationspage.searchOrderTrendItemsIncludingDeleted")}
    </Button>
    {open && <HistoryItemSearch storeId={storeId} purpose="TREND" value={choice} onSelect={setChoice} />}
    {item ? <OrderTrend storeId={storeId} item={item}
      result={String(item.id) === String(selected?.id) ? result : null} />
      : <p>{t("recommendationspage.selectARecommendationItemOrSearchForAnItem")}</p>}
  </>
}
