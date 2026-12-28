import { t } from '../../i18n/index.js'
import { useCallback, useState } from 'react'
import { HistoryItemSearch, HistoryItemName, itemLabel, koreanTime } from './HistoryItemSearch.jsx'
import { getRecommendation, listRecommendations } from '../../api/recommendationApi.js'
import { formatTurnoverMetric as format } from '../../api/turnoverJson.js'
import { routes } from '../../app/routes.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusBadge, StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { isMaxPage } from '../../utils/pagination.js'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { EntryPager } from '../inventory/EntryHistory.jsx'
import { ItemGlyph } from '../items/ItemGlyph.jsx'
import { RecommendationResult, sources } from './RecommendationResult.jsx'
import { useRecommendationRead } from './useRecommendationRead.js'
import { usePagedList } from '../../hooks/usePagedList.js'

const initialFilters = { itemId: '', item: null, fromDate: '', toDate: '' }
/** 이용권이 만료된 점주도 자신의 점포 이력을 열람할 수 있다. */
export function RecommendationHistoryPage({ account, storeId }) {
  if (account?.role !== 'OWNER') return <AccessErrorPage error={{ code: 'ACCESS_DENIED' }} account={account} />
  return <History key={`${account.accountId}:${storeId}`} storeId={storeId} />
}

/** 필터 변경 시 첫 페이지로 돌아가고 페이지 이동 시 검색 조건을 보존한다. */
function History({ storeId }) {
  const load = useCallback(({ filters, page, size, signal }) =>
    listRecommendations(storeId, { ...filters, page, size }, signal), [storeId])
  const [reset, setReset] = useState(0)
  const list = usePagedList(load, { initialFilters, validate: filters => !invalidDates(filters) })
  const { filters, setFilters } = list
  const invalid = invalidDates(filters)
  function change(event) {
    setFilters({ ...filters, [event.target.name]: event.target.value })
  }
  return <section className="min-w-0 space-y-5">
    <header className="flex flex-wrap items-center justify-between gap-2">
      <h1 className="page-title">{t("layoutnavigation.recommendationHistory")}</h1>
      <a className="purchase-link" href={routes.storeRecommendations(storeId)}>
        <Icon name="spark" size={16} />{t("recommendationhistorypage.backToOrderRecommendations")}</a>
    </header>
    <EntryCard heading={t("recommendationhistorypage.searchRecommendationHistory")} icon="search" tools={
      <Button secondary className="ml-auto min-h-9 px-2 py-1 text-xs"
        onClick={() => { setFilters(initialFilters); setReset(reset + 1) }}>{t("recommendationhistorypage.resetSearchCriteria")}</Button>
    }>
      <div className="recommendation-filters">
        <HistoryItemSearch key={reset} storeId={storeId} purpose="HISTORY" value={filters.item}
          onSelect={item => setFilters({ ...filters, item, itemId: item?.itemId ?? '' })} />
        <TextField label={t("recommendationhistorypage.calculationStartDateKorea")} type="date" name="fromDate" value={filters.fromDate} onChange={change} />
        <TextField label={t("recommendationhistorypage.calculationEndDateKorea")} type="date" name="toDate" value={filters.toDate} onChange={change}
          error={invalid ? t("receiptform.theEndDateCannotBeBeforeTheStartDate") : undefined} />
      </div>
    </EntryCard>
    {!invalid && <HistoryList storeId={storeId} list={list} />}
  </section>
}

/** 잘못된 기간은 입력에 표시하고 이력 조회는 보류한다. */
function invalidDates({ fromDate, toDate }) {
  return Boolean(fromDate && toDate && fromDate > toDate)
}

/** 목록 조회가 바뀌면 펼쳐 둔 상세 요청도 함께 종료한다. */
function HistoryList({ storeId, list }) {
  const { data, pending, error, retry, page, setPage, info } = list
  if (pending) return <StatusMessage kind="loading">{t("recommendationhistorypage.loadingRecommendationHistory")}</StatusMessage>
  if (error) return <ReadError error={error} retry={retry} />
  const beyondLimit = isMaxPage(page) && BigInt(page + 1) * BigInt(data.size) < info.total
  return <section aria-label={t("recommendationhistorypage.recommendationHistoryList")} className="space-y-3">
    <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
      <strong className="text-sm">{t("billingpanels.total") + " "}{format(data.totalElements)}{t("headernotifications.items")}</strong>
      <p className="text-[13px] text-muted">{t("recommendationhistorypage.timesUseKoreaTimeItemNamesAreCurrentOr")}</p>
    </div>
    {!data.items.length && <StatusMessage kind="empty">{t("recommendationhistorypage.noRecommendationHistoryMatchesTheCriteria")}</StatusMessage>}
    {data.items.map(row => <HistoryEntry key={row.id} storeId={storeId} row={row} />)}
    {(info.hasPrevious || info.hasNext) && <EntryPager label={t("recommendationhistorypage.recommendationHistoryPage")} page={page} result={data} onPage={setPage} showPageCount />}
    {beyondLimit && <StatusMessage>{t("recommendationhistorypage.theAvailablePageRangeWasExceededNarrowTheSearch")}</StatusMessage>}
  </section>
}

/** 선택한 행 바로 아래에서 과거 결과를 열고 목록 위치를 유지한다. */
function HistoryEntry({ storeId, row }) {
  const [open, setOpen] = useState(false)
  return <article className="entry-card">
    <div className="recommendation-record">
      <div className="flex min-w-0 items-start gap-2.5">
        <ItemGlyph name={row.itemName} />
        <div className="min-w-0 space-y-1">
          <h2 className="font-bold"><HistoryItemName item={row} /></h2>
          <p className="text-[13px] text-muted"><time dateTime={row.calculatedAt}>{koreanTime.format(new Date(row.calculatedAt))}</time>{" " + t("recommendationhistorypage.calculated")}</p>
          <p className="text-[13px]">{row.targetMonth}{" " + t("recommendationhistorypage.targetPlannedReceiptDate") + " "}<time className="whitespace-nowrap">{row.expectedReceiptOn}</time></p>
        </div>
      </div>
      <div className="recommendation-quantity">
        <strong className="text-lg text-accent">{row.recommendedQuantity === null ? '—' : `${format(row.recommendedQuantity)} ${row.unit}`}</strong>
        <StatusBadge kind={row.recommendedQuantity === null ? 'warning' : 'info'}>{sources[row.sourceType] ?? row.sourceType}</StatusBadge>
        {row.recommendedQuantity === null && <p className="text-sm">{row.explanation}</p>}
      </div>
      {row.id && <Button secondary aria-expanded={open} onClick={() => setOpen(!open)}>{open ? t("recommendationhistorypage.closeDetails") : t("billingpanels.viewDetails")}</Button>}
    </div>
    {open && <div className="entry-fields border-t border-line"><HistoryDetail storeId={storeId} id={row.id} /></div>}
  </article>
}

/** 저장된 상세 응답만 렌더링하여 현재 설정이나 최근 추천으로 덮어쓰지 않는다. */
function HistoryDetail({ storeId, id }) {
  const { data, pending, error, retry } = useRecommendationRead(getRecommendation, storeId, id)
  if (pending) return <StatusMessage kind="loading">{t("recommendationhistorypage.loadingCalculationTimeBasis")}</StatusMessage>
  if (error) return <ReadError error={error} retry={retry} />
  return <RecommendationResult result={data} itemName={itemLabel(data)} historical />
}

/** 실패한 조회만 재시도하며 다른 점포의 이력은 노출하지 않는다. */
function ReadError({ error, retry }) {
  return <div className="space-y-2">
    <FormError error={error} />
    {Object.values(error.fields ?? {}).map(message => <p key={message}>{message}</p>)}
    {[403, 404].includes(error.status) ? <p>{t("recommendationhistorypage.thisRecommendationHistoryIsNotAvailableInTheCurrent")}</p>
      : <Button secondary onClick={retry}>{t("boardcontrols.reload")}</Button>}
  </div>
}
