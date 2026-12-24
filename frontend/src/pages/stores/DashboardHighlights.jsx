import { useState } from 'react'
import { routes } from '../../app/routes.js'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { ItemGlyph } from '../items/ItemGlyph.jsx'
import { formatAmount, unitLabels } from '../items/itemDisplay.js'
import { soldItemCount, topSellers } from './dashboardState.js'

/** 추이 자료가 있는 월별 지표에만 보조 그래프를 그린다. */
function Sparkline({ values }) {
  if (!values || values.length < 2) return null
  const numbers = values.slice(-12).map(Number)
  const min = Math.min(...numbers)
  const span = Math.max(...numbers) - min
  const points = numbers.map((value, index) => {
    const x = 72 * index / (numbers.length - 1)
    const y = span ? 23 - (value - min) / span * 20 : 14
    return `${x},${y}`
  }).join(' ')
  return <svg aria-hidden="true" viewBox="0 0 72 28" className="dashboard-spark">
    <polygon fill="currentColor" opacity=".11" points={`0,28 ${points} 72,28`} />
    <polyline fill="none" stroke="currentColor" strokeWidth="1.8" points={points} />
  </svg>
}

/** 지표 전체를 하나의 링크 또는 버튼으로 제공한다. */
function Metric({ title, icon, value, unit = '개', hint, trend, tone, href, onClick }) {
  const amount = formatAmount(value, '')
  const Tag = href ? 'a' : 'button'
  const action = href ? { href } : { type: 'button', onClick, disabled: value == null, 'aria-haspopup': 'dialog' }
  return <Tag {...action} className="stock-metric dashboard-metric" data-tone={tone}>
    <span className="flex items-center gap-1.5 font-bold sm:gap-2">
      <span className="item-glyph"><Icon name={icon} size={16} /></span>{title}
    </span>
    <strong data-long={amount.length > 10}>{amount}{value != null && <small>{unit}</small>}</strong>
    <span className="flex items-center text-xs font-medium">{hint}<Icon name="right" size={12} /></span>
    <Sparkline values={trend} />
  </Tag>
}

/** 매출·판매는 조회 종료 월, 재고는 현재 활성 품목을 기준으로 한다. */
export function DashboardHighlights({ months, storeId, counts, catalogError, endMonth, currentMonth, showRevenue }) {
  const sold = months.map(soldItemCount)
  const month = Number(endMonth.slice(-2)) + '월'
  const ready = counts && !counts.pending && !counts.failed
  const stockHint = catalogError || counts?.failed ? '조회 실패' : '재고 확인 중'
  const items = routes.storeItems(storeId)
  return <div role="group" aria-label="점포 운영 지표" className="grid grid-cols-2 gap-2.5 sm:gap-4 md:grid-cols-4">
    <Metric title={month + ' 매출'} icon="wallet" value={months.at(-1)?.revenue} unit="원"
      hint={currentMonth === endMonth ? '현재 집계 중' : '월 매출 합계'} trend={months.map(row => row.revenue)} onClick={showRevenue} />
    <Metric title={month + ' 판매 품목'} icon="receipt" tone="sales" value={sold.at(-1)}
      hint="순판매량 1 이상" trend={sold} href={`/stores/${storeId}/sales`} />
    <Metric title="등록 품목 (현재 기준)" icon="box" tone="items" value={counts?.all}
      hint={ready ? `정상 ${counts.normal} · 과잉 ${counts.high}` : stockHint} href={items} />
    <Metric title="재고 부족 (현재 기준)" icon="alert" tone="shortage" value={ready ? counts.low : null}
      hint={ready ? counts.low ? '입고 필요' : '부족 품목 없음' : stockHint} href={items + '?stock=low'} />
  </div>
}

/** 단위별 순위는 종료 월의 판매량으로 정한다. 삭제된 품목은 당시 실적만 표시한다. */
export function TopSellers({ month, itemNames, onSelect }) {
  const [unit, setUnit] = useState('EA')
  const ranking = topSellers(month.itemSales, unit)
  return <section className="dashboard-panel" aria-labelledby="ranking-title">
    <div className="dashboard-heading">
      <h2 id="ranking-title">판매 상위 품목</h2>
      <span>{Number(month.month.slice(-2))}월 순판매량</span>
      <select className="field ml-auto" aria-label="판매 순위 기준 단위" value={unit} onChange={event => setUnit(event.target.value)}>
        {Object.entries(unitLabels).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
      </select>
    </div>
    {ranking.length ? <ol className="dashboard-ranking">
      {ranking.map(sale => {
        const name = itemNames?.get(String(sale.itemId))
        const width = Number(BigInt(sale.quantity) * 1000n / BigInt(ranking[0].quantity)) / 10
        const Tag = name ? 'button' : 'div'
        const action = name ? { type: 'button', 'aria-haspopup': 'dialog', onClick: () => onSelect(sale.itemId) } : {}
        return <li key={sale.itemId}>
          <Tag {...action}>
            <span className="flex min-w-0 items-center gap-2">
              <ItemGlyph name={name ?? sale.itemName} />
              <span>{name ?? sale.itemName}{itemNames && !name && <small className="ml-1 text-muted">비활성</small>}</span>
            </span>
            <span aria-hidden="true" className="h-1.5 rounded-full bg-highlight">
              <span className="block h-full rounded-full bg-plot" style={{ width: width + '%' }} />
            </span>
            <strong className="text-right">{formatAmount(sale.quantity, unit)}</strong>
          </Tag>
        </li>
      })}
    </ol> : <div className="p-4">
      <StatusMessage kind="empty">선택한 단위({unitLabels[unit]})로 순판매량이 1 이상인 품목이 없습니다.</StatusMessage>
    </div>}
  </section>
}
