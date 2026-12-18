export { formatMetric } from '../../components/charts/chartValue.js'

/** 한국 업무 월 기준 최근 6개월을 구한다. */
export function recentMonths(now = new Date()) {
  const parts = new Intl.DateTimeFormat('en', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit' }).formatToParts(now)
  const year = Number(parts.find(p => p.type === 'year').value), month = Number(parts.find(p => p.type === 'month').value)
  const start = new Date(Date.UTC(year, month - 6, 1))
  return { fromMonth: `${start.getUTCFullYear()}-${String(start.getUTCMonth() + 1).padStart(2, '0')}`, toMonth: `${year}-${String(month).padStart(2, '0')}` }
}

/** 전년 동월을 API가 지원하는 연도 안에서만 조회한다. */
export function previousMonth(month) {
  const year = Number(month.slice(0, 4)) - 1
  return year >= 1000 ? String(year) + month.slice(4) : undefined
}

/** 서버가 구분한 품목과 단위를 함께 비교하며 이력이 없는 달은 0으로 채운다. */
export function salesSeries(months) {
  const series = new Map()
  months.forEach(({ itemSales }, index) => {
    for (const { itemId, itemName, unit, quantity } of itemSales) {
      const key = `${itemId}:${unit}`
      if (!series.has(key)) series.set(key, { itemId, itemName, unit, values: Array(months.length).fill(0) })
      series.get(key).values[index] = quantity
    }
  })
  return [...series.values()]
}

/** 같은 기준 단위 안에서 순판매량이 양수인 품목을 원본 정수로 비교한다. */
export function topSellers(sales, unit) {
  return sales.filter(item => item.unit === unit && BigInt(item.quantity) > 0n)
    .sort((a, b) => BigInt(a.quantity) === BigInt(b.quantity) ? 0 : BigInt(a.quantity) > BigInt(b.quantity) ? -1 : 1)
    .slice(0, 5)
}

/** 취소·정정으로 해당 월에 순감소한 품목은 판매 품목 수에 포함하지 않는다. */
export function soldItemCount(month) {
  return new Set(month.itemSales.filter(item => BigInt(item.quantity) > 0n).map(item => String(item.itemId))).size
}

/** 전년 조회가 비어 있거나 실패한 경우와 실제 판매량 0을 구분한다. */
export function compareSeries(months, previous, item) {
  const byMonth = new Map(previous?.map(month => [month.month, month]))
  return months.map(({ month }) => {
    const row = byMonth.get(previousMonth(month))
    if (!row) return null
    if (!item) return row.revenue
    return row.itemSales.find(sale => String(sale.itemId) === String(item.itemId) && sale.unit === item.unit)?.quantity ?? 0
  })
}

/** 새 요청과 화면 종료는 이전 요청의 성공·실패를 모두 무효화한다. */
export function createDashboardRequest(fetchDashboard) {
  let generation = 0
  let controller
  let snapshot = { pending: true, data: null, error: null }
  const listeners = new Set()
  const publish = value => { snapshot = value; for (const listener of listeners) listener() }
  return {
    getSnapshot: () => snapshot,
    subscribe: listener => { listeners.add(listener); return () => listeners.delete(listener) },
    cancel: () => {
      generation++
      controller?.abort()
      controller = undefined
    },
    async load(storeId, range) {
      controller?.abort()
      controller = new AbortController()
      const current = ++generation
      const activeController = controller
      publish({ pending: true, data: null, error: null })
      try {
        const data = await fetchDashboard(storeId, range, activeController.signal)
        if (current === generation) publish({ pending: false, data: { ...data, months: [...data.months].sort((a, b) => a.month.localeCompare(b.month)) }, error: null })
      } catch (error) {
        if (current === generation) publish({ pending: false, data: null, error })
      } finally {
        if (controller === activeController) controller = undefined
      }
    },
  }
}
