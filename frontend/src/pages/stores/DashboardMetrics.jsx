import { chartScale, recentMonths, salesSeries, formatMetric as number } from './dashboardState.js'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'

/** 음수·양수를 같은 축으로 표시하고 0은 기준선에 점으로 표시한다. */
function MonthlyChart({ months, values, title, unit, currentMonth }) {
  const scale = chartScale(values)
  const zero = scale.position(0)
  return <figure className="space-y-2 rounded-lg border border-[#dce4dc] p-3">
    <figcaption className="font-semibold">{title} ({unit})</figcaption>
    <p className="text-xs text-[#5d6f62]">축: {number(scale.min)} ~ {number(scale.max)} {unit} · 세로선: 0</p>
    {months.map((month, index) => {
      const value = values[index], position = scale.position(value)
      return <div key={month.month} className="grid grid-cols-[5rem_minmax(0,1fr)] items-center gap-2 text-xs">
        <span>{month.month}{month.month === currentMonth && <span className="block text-[#53745d]">집계 중</span>}</span>
        <div><svg viewBox="-2 0 104 16" preserveAspectRatio="none" className="h-5 w-full" role="img" aria-label={`${month.month} ${number(value)} ${unit}`}>
          <line x1={zero} x2={zero} y1="0" y2="16" stroke="#607568" strokeWidth="0.6" />
          {value === 0 ? <circle cx={zero} cy="8" r="1.5" fill="#204d35" />
            : <rect x={Math.min(zero, position)} y="3" width={Math.abs(position - zero)} height="10" fill={value < 0 ? '#b44938' : '#34704d'} />}
        </svg><span className="block text-right tabular-nums">{number(value)} {unit}</span></div>
      </div>
    })}
  </figure>
}

/** 차트와 같은 값의 표를 제공하며 단위가 다른 품목 수량은 합산하지 않는다. */
export function DashboardMetrics({ months, currentMonth = recentMonths().toMonth }) {
  const items = salesSeries(months)
  const empty = months.length === 0 || months.every(month => month.revenue === 0 && month.itemSales.length === 0)
  return <div className="min-w-0 space-y-4">
    {empty && <StatusMessage>조회 기간에 집계된 판매 기록이 없습니다. 기록 없는 월의 매출과 판매량은 0입니다.</StatusMessage>}
    {months.length > 0 && <>
      <MonthlyChart months={months} values={months.map(month => month.revenue)} title="월별 매출" unit="원" currentMonth={currentMonth} />
      <div className="grid gap-3 lg:grid-cols-2">{items.map(item => <MonthlyChart key={`${item.itemId}:${item.unit}`} months={months}
        values={item.values} title={`품목 #${item.itemId} 순판매량`} unit={item.unit} currentMonth={currentMonth} />)}</div>
      {items.length === 0 && <p className="text-sm text-[#5d6f62]">품목별 판매 기록이 없습니다.</p>}
      <div className="overflow-x-auto" tabIndex={0} role="region" aria-label="월별 통계 표">
        <table className="w-full whitespace-nowrap text-right text-sm tabular-nums">
          <caption className="pb-3 text-left font-semibold">월별 매출·품목별 순판매량 상세</caption>
          <thead><tr className="border-b border-[#c9d6cb]"><th scope="col" className="p-3 text-left">월</th><th scope="col" className="p-3">매출 (원)</th>
            {items.map(item => <th scope="col" className="p-3" key={`${item.itemId}:${item.unit}`}>품목 #{item.itemId} ({item.unit})</th>)}</tr></thead>
          <tbody>{months.map((month, index) => <tr className="border-b border-[#e6ece6]" key={month.month}>
            <th scope="row" className="p-3 text-left font-medium">{month.month}{month.month === currentMonth && <span className="ml-2 text-xs text-[#53745d]">집계 중</span>}</th>
            <td className="p-3">{number(month.revenue)}</td>{items.map(item => <td className="p-3" key={`${item.itemId}:${item.unit}`}>{number(item.values[index])}</td>)}
          </tr>)}</tbody>
        </table>
      </div>
      <p className="text-xs text-[#5d6f62]">음수는 판매 정정·취소에 따른 순감소입니다. 기록 없는 월은 0으로 표시합니다. 품목은 식별자와 기준 단위로 구분합니다.</p>
    </>}
  </div>
}
