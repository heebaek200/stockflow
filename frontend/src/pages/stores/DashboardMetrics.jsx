import { useMemo } from 'react'
import { recentMonths, salesSeries, formatMetric as number } from './dashboardState.js'
import { MonthlyBarChart } from '../../components/charts/MonthlyBarChart.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'

/** 차트와 같은 값의 표를 제공하며 단위가 다른 품목 수량은 합산하지 않는다. */
export function DashboardMetrics({ months, currentMonth = recentMonths().toMonth }) {
  const items = useMemo(() => salesSeries(months), [months])
  const labels = useMemo(() => months.map(month => month.month), [months])
  const revenues = useMemo(() => months.map(month => month.revenue), [months])
  const empty = months.length === 0 || months.every(month => month.revenue === 0 && month.itemSales.length === 0)
  return <div className="min-w-0 space-y-4">
    {empty && <StatusMessage>조회 기간에 집계된 판매 기록이 없습니다. 기록 없는 월의 매출과 판매량은 0입니다.</StatusMessage>}
    {months.length > 0 && <>
      <MonthlyBarChart labels={labels} values={revenues} title="월별 매출" unit="원" currentMonth={currentMonth} />
      <div className="grid gap-3 lg:grid-cols-2">{items.map(item => <MonthlyBarChart key={`${item.itemId}:${item.unit}`} labels={labels}
        values={item.values} title={`${item.itemName} · #${item.itemId} 순판매량`} unit={item.unit} currentMonth={currentMonth} />)}</div>
      {items.length === 0 && <p className="text-sm text-[#5d6f62]">품목별 판매 기록이 없습니다.</p>}
      <div className="overflow-x-auto" tabIndex={0} role="region" aria-label="월별 통계 표">
        <table className="w-full whitespace-nowrap text-right text-sm tabular-nums">
          <caption className="pb-3 text-left font-semibold">월별 매출·품목별 순판매량 상세</caption>
          <thead><tr className="border-b border-[#c9d6cb]"><th scope="col" className="p-3 text-left">월</th><th scope="col" className="p-3">매출 (원)</th>
            {items.map(item => <th scope="col" className="p-3" key={`${item.itemId}:${item.unit}`}>{item.itemName} · #{item.itemId} ({item.unit})</th>)}</tr></thead>
          <tbody>{months.map((month, index) => <tr className="border-b border-[#e6ece6]" key={month.month}>
            <th scope="row" className="p-3 text-left font-medium">{month.month}{month.month === currentMonth && <span className="ml-2 text-xs text-[#53745d]">집계 중</span>}</th>
            <td className="p-3">{number(month.revenue)}</td>{items.map(item => <td className="p-3" key={`${item.itemId}:${item.unit}`}>{number(item.values[index])}</td>)}
          </tr>)}</tbody>
        </table>
      </div>
      <p className="text-xs text-[#5d6f62]">음수는 판매 정정·취소에 따른 순감소입니다. 기록 없는 월은 0으로 표시합니다. 품목은 현재 이름을 표시하며 식별자와 기준 단위로 구분합니다.</p>
    </>}
  </div>
}
