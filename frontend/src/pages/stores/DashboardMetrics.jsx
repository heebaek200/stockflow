import { t } from '../../i18n/index.js'
import { useMemo, useState } from 'react'
import { MonthlyCanvas } from '../../components/charts/MonthlyBarChart.jsx'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { unitLabels } from '../items/itemDisplay.js'
import { DashboardHighlights, TopSellers } from './DashboardHighlights.jsx'
import { compareSeries, formatMetric as number, recentMonths, salesSeries } from './dashboardState.js'
import { dashboardBarOptions } from './dashboardChart.js'

/** 선택 지표의 비교 표와 전체 품목별 원본 표를 함께 제공한다. */
function MonthlyTable({ months, items, currentMonth, values, comparison, unit }) {
  const [all, setAll] = useState(false)
  return <div className="space-y-3">
    <table className="dashboard-data w-full table-fixed text-right text-sm" aria-label={t("dashboardmetrics.compareSameMonthLastYear")}>
      <thead><tr><th scope="col">{t("dashboardchart.month")}</th><th scope="col">{t("dashboardmetrics.queryPeriod")}{unit})</th><th scope="col">{t("dashboardmetrics.sameMonthLastYear")}{unit})</th></tr></thead>
      <tbody>{months.map(({ month }, index) => <tr key={month}>
        <th scope="row">{month}{month === currentMonth && <small className="block text-muted">{t("dashboardmetrics.aggregating")}</small>}</th>
        <td>{number(values[index])}</td>
        <td>{comparison[index] == null ? '—' : number(comparison[index])}</td>
      </tr>)}</tbody>
    </table>
    <p className="text-xs text-muted">{t("dashboardmetrics.negativeValuesAreNetDecreasesFromCorrectionsOrCancellations")}</p>
    <details onToggle={event => setAll(event.currentTarget.open)}>
      <summary className="py-2 text-sm font-semibold text-accent">{t("dashboardmetrics.monthlyRevenueAndItemNetSalesDetails")}</summary>
      {all && <div className="overflow-x-auto" tabIndex={0} role="region" aria-label={t("dashboardmetrics.monthlyStatisticsTable")}>
        <table className="dashboard-data w-full text-right text-sm whitespace-nowrap">
          <thead><tr><th scope="col">{t("dashboardchart.month")}</th><th scope="col">{t("dashboardmetrics.revenueKrw")}</th>
            {items.map(item => <th scope="col" key={item.key}>{item.itemName} ({item.unit})</th>)}</tr></thead>
          <tbody>{months.map((month, index) => <tr key={month.month}>
            <th scope="row">{month.month}{month.month === currentMonth && " " + t("monthlybarchart.aggregating")}</th>
            <td>{number(month.revenue)}</td>{items.map(item => <td key={item.key}>{number(item.values[index])}</td>)}
          </tr>)}</tbody>
        </table>
      </div>}
    </details>
  </div>
}

/** 한 차트에서 매출과 품목별 수량을 전환하고 단위가 다른 판매량은 합산하지 않는다. */
export function DashboardMetrics({ months, previous, currentMonth = recentMonths().toMonth, endMonth, storeId,
  counts, catalogError, itemNames, onSelect, compareError, retryComparison }) {
  const [selected, setSelected] = useState('')
  const [details, setDetails] = useState(false)
  const items = useMemo(() => salesSeries(months).map(item => ({
    ...item, key: `${item.itemId}:${item.unit}`, itemName: itemNames?.get(String(item.itemId)) ?? item.itemName,
  })), [months, itemNames])
  const labels = useMemo(() => months.map(month => month.month), [months])
  const revenues = useMemo(() => months.map(month => month.revenue), [months])
  const item = items[selected]
  const values = item?.values ?? revenues
  const title = item ? item.itemName + " " + t("dashboardmetrics.netSalesQuantity") : t("dashboardmetrics.monthlyRevenue")
  const unit = item ? unitLabels[item.unit] : t("paymentsmoketest.krw")
  const comparison = useMemo(() => compareSeries(months, previous, item), [months, previous, item])
  const hasComparison = comparison.some(value => value != null)
  const year = labels[0]?.slice(0, 4)
  const oneYear = year === labels.at(-1)?.slice(0, 4)
  const empty = months.every(month => BigInt(month.revenue) === 0n && !month.itemSales.length)
  const large = [...values, ...comparison].some(value => !Number.isSafeInteger(Number(value)))
  return <>
    <DashboardHighlights months={months} endMonth={endMonth ?? labels.at(-1) ?? currentMonth} currentMonth={currentMonth}
      counts={counts} catalogError={catalogError} storeId={storeId} showRevenue={() => { setSelected(''); setDetails(true) }} />
    {empty && <StatusMessage kind="empty">{t("dashboardmetrics.noSalesRecordsAggregatedInThisPeriodMonthsWithout")}</StatusMessage>}
    {months.length > 0 && <div className="dashboard-graphs">
      <section className="dashboard-panel" aria-label={t("dashboardmetrics.monthlyOperations")}>
        <div className="dashboard-heading">
          <label className="dashboard-series">
            <select aria-label={t("dashboardmetrics.revenueOrItemNetSalesQuantity")} value={selected} onChange={event => setSelected(event.target.value)}>
              <option value="">{t("dashboardmetrics.monthlyRevenue")}</option>
              {items.map((option, index) => <option key={option.key} value={index}>
                {option.itemName}{" " + t("dashboardmetrics.netSalesQuantityContext856")}{unitLabels[option.unit]})
              </option>)}
            </select>
            <Icon name="down" size={15} />
          </label>
          <div className="dashboard-legend">
            <span>{oneYear ? year + t("dashboardmetrics.year") : t("dashboardchart.queryPeriod")}</span>
            {hasComparison && <span>{oneYear ? Number(year) - 1 + t("dashboardmetrics.year") : t("dashboardchart.sameMonthLastYear")}</span>}
          </div>
          <button type="button" aria-haspopup="dialog" className="ml-auto flex min-h-9 items-center gap-1 text-sm font-semibold text-accent"
            onClick={() => setDetails(true)}><Icon name="table" size={15} />{t("dashboardmetrics.detailedTable")}</button>
        </div>
        <div className="dashboard-plot" role="region" aria-label={t("dashboardmetrics.monthlyTrend")} tabIndex={0}>
          <div className="relative h-full" style={{ minWidth: labels.length <= 6 ? 0 : Math.min(labels.length * 48, 8192) }}>
            <MonthlyCanvas labels={labels} values={values} previous={comparison} title={title} unit={unit}
              currentMonth={currentMonth} options={dashboardBarOptions} />
          </div>
        </div>
        {compareError && <div className="mx-4 mb-3 flex flex-wrap items-center gap-2 text-sm">
          <StatusMessage warning>{t("dashboardmetrics.unableToLoadTheSameMonthLastYear")}</StatusMessage>
          <button type="button" className="font-semibold text-accent" onClick={retryComparison}>{t("dashboardmetrics.reloadPreviousYear")}</button>
        </div>}
        {large && <p className="px-4 pb-3 text-xs text-muted">{t("dashboardmetrics.axesAndCoordinatesAreApproximateSeeTooltipsAndDetails")}</p>}
      </section>
      <TopSellers month={months.at(-1)} itemNames={itemNames} onSelect={onSelect} />
    </div>}
    {details && <DetailDialog title={title} onClose={() => setDetails(false)}>
      <MonthlyTable months={months} items={items} currentMonth={currentMonth} values={values} comparison={comparison} unit={unit} />
    </DetailDialog>}
  </>
}
