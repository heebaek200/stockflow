/** 표와 차트의 수치 라벨은 64비트 정수를 그대로 표시한다. */
export function formatMetric(value) {
  return (typeof value === 'string' ? BigInt(value) : value).toLocaleString('ko-KR')
}

/** 한국 업무 월 기준 최근 6개월을 구한다. */
export function recentMonths(now = new Date()) {
  const parts = new Intl.DateTimeFormat('en', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit' }).formatToParts(now)
  const year = Number(parts.find(p => p.type === 'year').value), month = Number(parts.find(p => p.type === 'month').value)
  const start = new Date(Date.UTC(year, month - 6, 1))
  return { fromMonth: `${start.getUTCFullYear()}-${String(start.getUTCMonth() + 1).padStart(2, '0')}`, toMonth: `${year}-${String(month).padStart(2, '0')}` }
}

/** 모든 값과 0을 포함하는 축을 사용한다. */
export function chartScale(values) {
  let min = 0n, max = 0n
  for (const value of values) {
    const integer = BigInt(value)
    if (integer < min) min = integer
    if (integer > max) max = integer
  }
  if (min === max) { min = -1n; max = 1n }
  // 표시값과 차이는 정수로 보존하고 SVG 비율만 부동소수점으로 바꾼다.
  return { min, max, position: value => Number(BigInt(value) - min) / Number(max - min) * 100 }
}

/** 품목과 기준 단위를 분리하고 기록 없는 월의 수량을 0으로 표시한다. */
export function salesSeries(months) {
  const items = new Map()
  for (const month of months) for (const item of month.itemSales) items.set(`${item.itemId}:${item.unit}`, item)
  return [...items.values()].map(item => ({ itemId: item.itemId, unit: item.unit,
    values: months.map(month => month.itemSales.find(value => value.itemId === item.itemId && value.unit === item.unit)?.quantity ?? 0),
  }))
}

/** 새 요청과 화면 종료는 이전 요청의 성공·실패를 모두 무효화한다. */
export function createDashboardRequest(fetchDashboard) {
  let generation = 0
  let snapshot = { pending: true, data: null, error: null }
  const listeners = new Set()
  const publish = value => { snapshot = value; for (const listener of listeners) listener() }
  return {
    getSnapshot: () => snapshot,
    subscribe: listener => { listeners.add(listener); return () => listeners.delete(listener) },
    cancel: () => { generation++ },
    async load(storeId, range) {
      const current = ++generation
      publish({ pending: true, data: null, error: null })
      try {
        const data = await fetchDashboard(storeId, range)
        if (current === generation) publish({ pending: false, data: { ...data, months: [...data.months].sort((a, b) => a.month.localeCompare(b.month)) }, error: null })
      } catch (error) {
        if (current === generation) publish({ pending: false, data: null, error })
      }
    },
  }
}
