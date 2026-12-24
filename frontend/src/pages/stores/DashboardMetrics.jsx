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
    <table className="dashboard-data w-full table-fixed text-right text-sm" aria-label="전년 동월 비교">
      <thead><tr><th scope="col">월</th><th scope="col">조회 기간 ({unit})</th><th scope="col">전년 동월 ({unit})</th></tr></thead>
      <tbody>{months.map(({ month }, index) => <tr key={month}>
        <th scope="row">{month}{month === currentMonth && <small className="block text-muted">집계 중</small>}</th>
        <td>{number(values[index])}</td>
        <td>{comparison[index] == null ? '—' : number(comparison[index])}</td>
      </tr>)}</tbody>
    </table>
    <p className="text-xs text-muted">음수는 정정·취소에 따른 순감소입니다. 기록이 없는 월은 0, 비교 자료를 조회하지 못한 월은 —로 표시합니다.</p>
    <details onToggle={event => setAll(event.currentTarget.open)}>
      <summary className="py-2 text-sm font-semibold text-accent">월별 매출·품목별 순판매량 상세</summary>
      {all && <div className="overflow-x-auto" tabIndex={0} role="region" aria-label="월별 통계 표">
        <table className="dashboard-data w-full text-right text-sm whitespace-nowrap">
          <thead><tr><th scope="col">월</th><th scope="col">매출 (원)</th>
            {items.map(item => <th scope="col" key={item.key}>{item.itemName} ({item.unit})</th>)}</tr></thead>
          <tbody>{months.map((month, index) => <tr key={month.month}>
            <th scope="row">{month.month}{month.month === currentMonth && ' · 집계 중'}</th>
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
  const title = item ? item.itemName + ' 순판매량' : '월별 매출'
  const unit = item ? unitLabels[item.unit] : '원'
  const comparison = useMemo(() => compareSeries(months, previous, item), [months, previous, item])
  const hasComparison = comparison.some(value => value != null)
  const year = labels[0]?.slice(0, 4)
  const oneYear = year === labels.at(-1)?.slice(0, 4)
  const empty = months.every(month => BigInt(month.revenue) === 0n && !month.itemSales.length)
  const large = [...values, ...comparison].some(value => !Number.isSafeInteger(Number(value)))
  return <>
    <DashboardHighlights months={months} endMonth={endMonth ?? labels.at(-1) ?? currentMonth} currentMonth={currentMonth}
      counts={counts} catalogError={catalogError} storeId={storeId} showRevenue={() => { setSelected(''); setDetails(true) }} />
    {empty && <StatusMessage kind="empty">조회 기간에 집계된 판매 기록이 없습니다. 기록 없는 월의 매출과 판매량은 0입니다.</StatusMessage>}
    {months.length > 0 && <div className="dashboard-graphs">
      <section className="dashboard-panel" aria-label="월별 운영">
        <div className="dashboard-heading">
          <label className="dashboard-series">
            <select aria-label="매출 또는 품목별 순판매량" value={selected} onChange={event => setSelected(event.target.value)}>
              <option value="">월별 매출</option>
              {items.map((option, index) => <option key={option.key} value={index}>
                {option.itemName} 순판매량 ({unitLabels[option.unit]})
              </option>)}
            </select>
            <Icon name="down" size={15} />
          </label>
          <div className="dashboard-legend">
            <span>{oneYear ? year + '년' : '조회 기간'}</span>
            {hasComparison && <span>{oneYear ? Number(year) - 1 + '년' : '전년 동월'}</span>}
          </div>
          <button type="button" aria-haspopup="dialog" className="ml-auto flex min-h-9 items-center gap-1 text-sm font-semibold text-accent"
            onClick={() => setDetails(true)}><Icon name="table" size={15} />상세 표</button>
        </div>
        <p className="text-xs text-muted">
          0선 아래의 음수 막대는 판매 정정·취소에 따른 순감소를 의미합니다.
        </p>
        <div className="dashboard-plot" role="region" aria-label="월별 추이" tabIndex={0}>
          <div className="relative h-full" style={{ minWidth: labels.length <= 6 ? 0 : Math.min(labels.length * 48, 8192) }}>
            <MonthlyCanvas labels={labels} values={values} previous={comparison} title={title} unit={unit}
              currentMonth={currentMonth} options={dashboardBarOptions} />
          </div>
        </div>
        {compareError && <div className="mx-4 mb-3 flex flex-wrap items-center gap-2 text-sm">
          <StatusMessage warning traceId={compareError.traceId}>전년 동월 자료를 불러오지 못했습니다.</StatusMessage>
          <button type="button" className="font-semibold text-accent" onClick={retryComparison}>전년 다시 조회</button>
        </div>}
        {large && <p className="px-4 pb-3 text-xs text-muted">축과 좌표는 근삿값입니다. 정확한 값은 툴팁과 상세 표에서 확인하세요.</p>}
      </section>
      <TopSellers month={months.at(-1)} itemNames={itemNames} onSelect={onSelect} />
    </div>}
    {details && <DetailDialog title={title} onClose={() => setDetails(false)}>
      <MonthlyTable months={months} items={items} currentMonth={currentMonth} values={values} comparison={comparison} unit={unit} />
    </DetailDialog>}
  </>
}
