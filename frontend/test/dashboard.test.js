import assert from 'node:assert/strict'
import test from 'node:test'
import { createDashboardRequest, recentMonths, salesSeries, formatMetric } from '../src/pages/stores/dashboardState.js'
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
