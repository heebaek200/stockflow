import { t } from '../../i18n/index.js'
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
function Metric({ title, icon, value, unit = t("comments.units"), hint, trend, tone, href, onClick }) {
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
  const month = Number(endMonth.slice(-2)) + t("dashboardchart.month")
  const ready = counts && !counts.pending && !counts.failed
  const stockHint = catalogError || counts?.failed ? t("entrylayout.loadFailed") : t("dashboardhighlights.checkingStock")
  const items = routes.storeItems(storeId)
  return <div role="group" aria-label={t("dashboardhighlights.storeOperatingMetrics")} className="grid grid-cols-2 gap-2.5 sm:gap-4 md:grid-cols-4">
    <Metric title={month + " " + t("dashboardhighlights.revenue")} icon="wallet" value={months.at(-1)?.revenue} unit={t("paymentsmoketest.krw")}
      hint={currentMonth === endMonth ? t("dashboardhighlights.currentlyAggregating") : t("dashboardhighlights.monthlyRevenueTotal")} trend={months.map(row => row.revenue)} onClick={showRevenue} />
    <Metric title={month + " " + t("itemdisplay.retailItem")} icon="receipt" tone="sales" value={sold.at(-1)}
      hint={t("dashboardhighlights.netSalesQuantityAtLeast1")} trend={sold} href={`/stores/${storeId}/sales`} />
    <Metric title={t("dashboardhighlights.registeredItems")} icon="box" tone="items" value={counts?.all}
      hint={ready ? t("dashboardhighlights.normalExcess", { v0: counts.normal, v1: counts.high }) : stockHint} href={items} />
    <Metric title={t("headernotifications.lowStock")} icon="alert" tone="shortage" value={ready ? counts.low : null}
      hint={ready ? counts.low ? t("itemlist.receiptNeeded") : t("dashboardhighlights.noLowStockItems") : stockHint} href={items + '?stock=low'} />
  </div>
}

/** 단위별 순위는 종료 월의 판매량으로 정한다. 삭제된 품목은 당시 실적만 표시한다. */
export function TopSellers({ month, itemNames, onSelect }) {
  const [unit, setUnit] = useState('EA')
  const ranking = topSellers(month.itemSales, unit)
  return <section className="dashboard-panel" aria-labelledby="ranking-title">
    <div className="dashboard-heading">
      <h2 id="ranking-title">{t("dashboardhighlights.topSellingItems")}</h2>
      <span>{Number(month.month.slice(-2))}{t("dashboardhighlights.monthlyNetSalesQuantity")}</span>
      <select className="field ml-auto" aria-label={t("dashboardhighlights.salesRankingBaseUnit")} value={unit} onChange={event => setUnit(event.target.value)}>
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
              <span>{name ?? sale.itemName}{itemNames && !name && <small className="ml-1 text-muted">{t("accountsummary.inactive")}</small>}</span>
            </span>
            <span aria-hidden="true" className="h-1.5 rounded-full bg-highlight">
              <span className="block h-full rounded-full bg-plot" style={{ width: width + '%' }} />
            </span>
            <strong className="text-right">{formatAmount(sale.quantity, unit)}</strong>
          </Tag>
        </li>
      })}
    </ol> : <div className="p-4">
      <StatusMessage kind="empty">{t("dashboardhighlights.selectedUnit")}{unitLabels[unit]}{t("dashboardhighlights.hasNoItemsWithNetSalesOfAtLeast")}</StatusMessage>
    </div>}
  </section>
}
