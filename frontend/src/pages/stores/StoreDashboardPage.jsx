import { t } from '../../i18n/index.js'
import { useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { getDashboard } from '../../api/dashboardApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { ItemWorkspace } from '../items/ItemsPage.jsx'
import { inventorySummary } from '../items/itemDisplay.js'
import { createDashboardRequest, previousMonth, recentMonths } from './dashboardState.js'
import { DashboardMetrics } from './DashboardMetrics.jsx'
import { TurnoverTable } from './TurnoverTable.jsx'
import { UsageClosurePanel } from './UsageClosurePanel.jsx'
import { isAccessError } from './useTurnover.js'

const fetchMonths = (id, filters, signal) => getDashboard(id, { ...filters, signal })

/** 비교 조회 실패가 원래 월별 통계를 지우지 않도록 요청 수명을 구분한다. */
function useMonths(storeId, range) {
  const request = useMemo(() => createDashboardRequest(fetchMonths), [storeId, range])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  useEffect(() => {
    if (range) void request.load(storeId, range)
    return request.cancel
  }, [request, storeId, range])
  return { ...state, retry: () => request.load(storeId, range) }
}

/** 조회를 누르기 전까지는 기간 변경을 차트와 순위에 반영하지 않는다. */
function MonthPicker({ fromMonth, toMonth, onApply, error, recent }) {
  const [draft, setDraft] = useState()
  const [validation, setValidation] = useState('')
  const label = fromMonth.replace('-', '. ') + ' – ' +
    (fromMonth.slice(0, 4) === toMonth.slice(0, 4) ? toMonth.slice(-2) : toMonth.replace('-', '. '))
  function apply(event) {
    event.preventDefault()
    if (!draft.fromMonth || !draft.toMonth || draft.fromMonth > draft.toMonth) {
      setValidation(t("storedashboardpage.enterBothStartAndEndMonthsWithTheStart"))
      return
    }
    onApply(draft)
    setDraft(undefined)
  }
  return <>
    <Button secondary aria-haspopup="dialog" aria-label={t("storedashboardpage.monthlyOperationsQuery", { v0: recent ? t("storedashboardpage.last6Months") + " " : '', v1: label })}
      onClick={() => { setValidation(''); setDraft({ fromMonth, toMonth }) }}>
      <Icon name="calendar" size={16} />{label}<Icon name="down" size={14} />
    </Button>
    {draft && <DetailDialog title={t("storedashboardpage.queryMonthlyOperations")} onClose={() => setDraft(undefined)}>
      <form onSubmit={apply} className="space-y-4">
        <div className="grid gap-3 sm:grid-cols-2">
          {['fromMonth', 'toMonth'].map((name, index) => <TextField key={name} label={index ? t("ordertrend.endMonth") : t("ordertrend.startMonth")}
            type="month" min="1000-01" max="9999-12" required value={draft[name]} error={error?.fields?.[name]}
            onChange={event => { setValidation(''); setDraft({ ...draft, [name]: event.target.value }) }} />)}
        </div>
        <p className="text-sm text-muted">{t("storedashboardpage.revenueItemCountsAndSalesRankingsUseTheEnd")}</p>
        {validation && <StatusMessage error>{validation}</StatusMessage>}
        <div className="flex justify-end gap-2">
          <Button secondary onClick={() => { onApply({}); setDraft(undefined) }}>{t("storedashboardpage.last6MonthsContext939")}</Button>
          <Button type="submit">{t("entryhistory.load")}</Button>
        </div>
      </form>
    </DetailDialog>}
  </>
}

/** 대시보드 권한을 잃으면 차트와 열려 있는 상세까지 함께 닫는다. */
export function StoreDashboardPage(props) {
  return <Dashboard key={`${props.storeId}:${props.account?.accountId}:${props.account?.role}`} {...props} />
}

function Dashboard({ account, storeId, store, onApiError }) {
  const [range, setRange] = useState({})
  const [error, setError] = useState(null)
  const reported = useRef(false)
  const report = useCallback(failure => {
    if (!isAccessError(failure) || reported.current) return
    reported.current = true
    setError(failure)
    onApiError?.(failure)
  }, [onApiError])
  const current = useMonths(storeId, range)
  const months = current.data?.months
  const recent = recentMonths()
  const fromMonth = months?.[0]?.month ?? range.fromMonth ?? recent.fromMonth
  const toMonth = months?.at(-1)?.month ?? range.toMonth ?? recent.toMonth
  const compareRange = useMemo(() => {
    if (!months?.length || !previousMonth(toMonth)) return null
    return { fromMonth: previousMonth(fromMonth) ?? '1000-01', toMonth: previousMonth(toMonth) }
  }, [months, fromMonth, toMonth])
  const comparison = useMonths(storeId, compareRange)
  const denied = [current.error, comparison.error].find(isAccessError)
  useEffect(() => { if (denied) report(denied) }, [denied, report])
  if (error || denied) return <AccessErrorPage error={error ?? denied} account={account} />

  return <ItemWorkspace account={account} storeId={storeId} onApiError={report}>
    {({ catalog, onSelect }) => <>
      <div className="dashboard-toolbar">
        <div className="flex flex-wrap items-center gap-2.5">
          <h1 className="page-title">{store?.name && <span className="sr-only">{store.name} </span>}{t("storedashboardpage.storeDashboard")}</h1>
          {toMonth === recent.toMonth && <span className="stock-badge">{Number(toMonth.slice(-2))}{t("storedashboardpage.monthAggregating")}</span>}
        </div>
        <div className="dashboard-tools">
          <MonthPicker fromMonth={fromMonth} toMonth={toMonth} recent={!range.fromMonth} error={current.error} onApply={setRange} />
          <UsageClosurePanel account={account} storeId={storeId} store={store} />
        </div>
      </div>
      {current.pending && <StatusMessage kind="loading">{t("storedashboardpage.loadingMonthlyStatistics")}</StatusMessage>}
      {current.error && <div className="panel"><FormError error={current.error} />
        <Button secondary onClick={current.retry}>{t("headernotifications.tryAgain")}</Button></div>}
      <DashboardContent storeId={storeId} catalog={catalog} onSelect={onSelect} report={report}
        months={months} comparison={comparison} endMonth={toMonth} currentMonth={recent.toMonth} />
    </>}
  </ItemWorkspace>
}

/** 카드와 순위, 회전율이 동일한 품목 목록·현재고를 참조한다. */
function DashboardContent({ storeId, catalog, onSelect, report, months, comparison, endMonth, currentMonth }) {
  const { items, stocks, error } = catalog
  useEffect(() => { if (error) report(error) }, [error, report])
  const summary = useMemo(() => inventorySummary(items, stocks), [items, stocks])
  const names = useMemo(() => items && new Map(items.map(item => [String(item.id), item.name])), [items])
  return <>
    {months && <DashboardMetrics months={months} previous={comparison.data?.months} compareError={comparison.error}
      retryComparison={comparison.retry} endMonth={endMonth} currentMonth={currentMonth}
      storeId={storeId} counts={summary.counts} catalogError={error} itemNames={names} onSelect={onSelect} />}
    <TurnoverTable storeId={storeId} catalog={catalog} summary={summary} onSelect={onSelect} onApiError={report} />
  </>
}
