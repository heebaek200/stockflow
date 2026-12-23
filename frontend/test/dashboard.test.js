import assert from 'node:assert/strict'
import test from 'node:test'
import { dashboardBarOptions } from '../src/pages/stores/dashboardChart.js'
import { createDashboardRequest, recentMonths, salesSeries, formatMetric, previousMonth, compareSeries, soldItemCount, topSellers } from '../src/pages/stores/dashboardState.js'
import { parseDashboardJson } from '../src/api/dashboardJson.js'

test('64비트 정수는 JSON 해석과 수치 표에서 반올림하지 않는다', () => {
  const data = parseDashboardJson('{"revenue":9223372036854775807,"quantity":-9223372036854775808,"month":"2026-12","message":"숫자 9223372036854775807"}')
  assert.equal(data.revenue, '9223372036854775807')
  assert.equal(formatMetric(data.revenue), '9,223,372,036,854,775,807')
  assert.equal(formatMetric(data.quantity), '-9,223,372,036,854,775,808')
  assert.equal(data.message, '숫자 9223372036854775807')
  const items = parseDashboardJson('[{"month":"2026-12","itemSales":[{"itemId":9007199254740992,"unit":"EA","quantity":0},{"itemId":9007199254740993,"unit":"EA","quantity":1}]}]')
  assert.equal(salesSeries(items).length, 2)
})

test('한국 월 기준 최근 6개월은 연도를 넘어간다', () => {
  assert.deepEqual(recentMonths(new Date('2026-12-31T16:00:00Z')), { fromMonth: '2026-08', toMonth: '2027-01' })
})

test('품목별 기준 단위를 분리하고 빈 월은 판매량 0으로 채운다', () => {
  const series = salesSeries([{ month: '2026-11', itemSales: [] }, { month: '2026-12', itemSales: [
    { itemId: 1, unit: 'EA', quantity: -3 }, { itemId: 2, unit: 'G', quantity: 0 }, { itemId: 3, unit: 'ML', quantity: 12 },
  ] }])
  assert.deepEqual(series.map(s => [s.unit, s.values]), [['EA', [0, -3]], ['G', [0, 0]], ['ML', [0, 12]]])
})

test('같은 이름의 품목도 식별자별로 분리하고 현재 품목명을 보존한다', () => {
  const series = salesSeries([{ month: '2026-12', itemSales: [
    { itemId: '9007199254740992', itemName: '같은 이름', unit: 'EA', quantity: -3 },
    { itemId: '9007199254740993', itemName: '같은 이름', unit: 'EA', quantity: 5 },
  ] }])
  assert.deepEqual(series.map(item => [item.itemId, item.itemName, item.values]), [
    ['9007199254740992', '같은 이름', [-3]], ['9007199254740993', '같은 이름', [5]],
  ])
})

test('두 점포 및 월 조건 변경의 느린 성공·실패 응답은 최신 지표를 덮어쓰지 않는다', async () => {
  const pending = []
  const request = createDashboardRequest((storeId, range) => new Promise((resolve, reject) => pending.push({ storeId, range, resolve, reject })))
  const first = request.load('1', {})
  const second = request.load('2', { fromMonth: '2026-01', toMonth: '2026-02' })
  const third = request.load('2', { fromMonth: '2026-03', toMonth: '2026-04' })
  pending[2].resolve({ months: [{ month: '2026-04', revenue: 2 }, { month: '2026-03', revenue: 1 }] })
  await third
  pending[0].resolve({ months: [{ month: '2026-01', revenue: 999 }] })
  pending[1].reject({ status: 403, code: 'ACCESS_DENIED' })
  await Promise.all([first, second])
  assert.deepEqual(request.getSnapshot().data.months.map(m => m.revenue), [1, 2])
})

for (const failure of [{ status: 403, code: 'ACCESS_DENIED' }, { status: 403, code: 'ENTITLEMENT_REQUIRED' }, { status: 500, code: 'INTERNAL_ERROR' }]) {
  test(`${failure.code}에서는 기존 지표를 제거하고 현재 점포·조건으로 재시도한다`, async () => {
    const calls = []
    let error
    const request = createDashboardRequest(async (...args) => { calls.push(args); if (error) throw error; return { months: [{ month: '2026-12', revenue: 10 }] } })
    const range = { fromMonth: '2026-11', toMonth: '2026-12' }
    await request.load('2', range)
    error = failure
    const failed = request.load('2', range)
    assert.equal(request.getSnapshot().data, null)
    await failed
    assert.equal(request.getSnapshot().error, failure)
    assert.equal(request.getSnapshot().data, null)
    error = null
    await request.load('2', range)
    assert.equal(calls[2][0], '2')
    assert.deepEqual(calls[2][1], range)
    assert.ok(calls[2][2] instanceof AbortSignal)
  })
}

test('화면 종료 후 응답은 상태를 바꾸지 않는다', async () => {
  let resolve
  const request = createDashboardRequest(() => new Promise(done => { resolve = done }))
  const loaded = request.load('1', {})
  request.cancel()
  resolve({ months: [] })
  await loaded
  assert.equal(request.getSnapshot().data, null)
})

test('판매 품목은 양수인 품목을 세고 순위는 단위별로 원본 정수 기준 최대 다섯 개를 표시한다', () => {
  const itemSales = ['9007199254740992', '9007199254740993', 9, 2, 8, 1, 0, -4].map((quantity, itemId) =>
    ({ itemId, unit: 'EA', quantity }))
  itemSales.push({ itemId: 8, unit: 'G', quantity: '9223372036854775807' })
  assert.equal(soldItemCount({ itemSales }), 7)
  assert.deepEqual(topSellers(itemSales, 'EA').map(item => item.itemId), [1, 0, 2, 4, 3])
  assert.deepEqual(topSellers(itemSales, 'G').map(item => item.itemId), [8])
  assert.deepEqual(topSellers(itemSales, 'ML'), [])
})

test('연도 경계에서 비교 월과 품목·단위를 맞추고 미조회와 실적 0을 구분한다', () => {
  const months = ['2026-12', '2027-01', '2027-02'].map(month => ({ month }))
  const previous = [
    { month: '2026-01', revenue: 0, itemSales: [{ itemId: 1, unit: 'EA', quantity: 30 }] },
    { month: '2025-12', revenue: -5, itemSales: [{ itemId: 1, unit: 'G', quantity: -1 }] },
  ]
  assert.equal(previousMonth('1000-12'), undefined)
  assert.deepEqual(compareSeries(months, previous), [-5, 0, null])
  assert.deepEqual(compareSeries(months, previous, { itemId: '1', unit: 'G' }), [-1, 0, null])
  assert.deepEqual(compareSeries(months, undefined), [null, null, null])
})

test('대시보드 막대는 연도별 범례 색상을 유지하고 툴팁은 정수 원문과 실제 연월을 표시한다', () => {
  const data = { labels: ['2026-12', '2027-01'], currentMonth: '2027-01', unit: '원',
    values: [-1, '9223372036854775807'], previous: [null, '9007199254740993'],
    palette: { bar: 'green', negative: 'red', previous: 'blue' } }
  const chart = dashboardBarOptions(data)
  assert.deepEqual(chart.data.labels, ['26.12', '27.01'])
  assert.equal(chart.data.datasets[0].backgroundColor, 'green')
  assert.equal(chart.data.datasets[1].backgroundColor, 'blue')
  assert.equal(chart.data.datasets[1].data[0], null)
  const label = chart.options.plugins.tooltip.callbacks.label
  assert.equal(label({ datasetIndex: 0, dataIndex: 1 }), '2027-01 · 집계 중  9,223,372,036,854,775,807 원')
  assert.equal(label({ datasetIndex: 1, dataIndex: 1 }), '2026-01  9,007,199,254,740,993 원')
  assert.equal(dashboardBarOptions({ ...data, previous: [null, null] }).data.datasets.length, 1)
})

for (const [title, unit, current, previous] of [
  ['월별 매출', '원', -113100, -45000],
  ['레몬 파운드 순판매량', '개', -1, -10],
]) {
  test(`${title} 양쪽 연도 모두 음수이면 범례 색상과 연월별 음수 원문을 유지한다`, () => {
    const chart = dashboardBarOptions({
      labels: ['2026-12'], values: [current], previous: [previous], title, unit,
      palette: { bar: 'green', previous: 'blue', negative: 'red' },
    })
    const [now, before] = chart.data.datasets
    assert.equal(now.backgroundColor, 'green')
    assert.equal(before.backgroundColor, 'blue')
    assert.deepEqual([now.data[0], before.data[0]], [current, previous])
    const label = chart.options.plugins.tooltip.callbacks.label
    assert.equal(label({ datasetIndex: 0, dataIndex: 0 }), `2026-12  ${current.toLocaleString('ko-KR')} ${unit}`)
    assert.equal(label({ datasetIndex: 1, dataIndex: 0 }), `2025-12  ${previous.toLocaleString('ko-KR')} ${unit}`)
  })
}
