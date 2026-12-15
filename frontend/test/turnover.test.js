import test from 'node:test'
import assert from 'node:assert/strict'
import { createTurnoverRequest, initialTurnoverRange, unavailableMessages } from '../src/pages/stores/turnoverState.js'
import { parseDashboardJson } from '../src/api/dashboardJson.js'

test('한국 업무일 기준 이번 달 기간을 사용한다', () => {
  assert.deepEqual(initialTurnoverRange(new Date('2026-11-30T15:00:00Z')), { fromDate: '2026-12-01', toDate: '2026-12-01' })
})
test('팀장 승인 사유별 문구와 정상 숫자 0을 구분한다', () => {
  assert.deepEqual(unavailableMessages, {
    NO_CLOSING_STOCK_DATA: '조회 기간에 평균을 계산할 수 있는 마감 재고가 없습니다.',
    ZERO_AVERAGE_CLOSING_STOCK: '평균 재고가 0이어서 회전율을 계산할 수 없습니다.',
    DIVISION_BY_ZERO: '사용자 수식에서 0으로 나누는 항목이 있습니다.',
  })
  const data = parseDashboardJson('{"turnover":0,"unavailableReason":null,"netSales":9223372036854775807}')
  assert.equal(data.turnover, 0)
  assert.equal(data.unavailableReason, null)
  assert.equal(data.netSales, '9223372036854775807')
})
test('점포·품목·기간 변경 및 화면 종료 뒤 늦은 성공·실패를 폐기한다', async () => {
  const calls = []
  const request = createTurnoverRequest((...args) => new Promise((resolve, reject) => calls.push({ args, resolve, reject })))
  const oldStore = request.load('1', '1', { fromDate: '2026-01-01' })
  const oldItem = request.load('2', '1', { fromDate: '2026-01-01' })
  const oldPeriod = request.load('2', '2', { fromDate: '2026-01-01' })
  const current = request.load('2', '2', { fromDate: '2026-12-01' })
  calls[3].resolve({ turnover: 0, unavailableReason: null })
  await current
  calls[0].resolve({ turnover: 123 })
  calls[1].reject(new Error('이전 품목 오류'))
  calls[2].resolve({ turnover: 999 })
  await Promise.all([oldStore, oldItem, oldPeriod])
  assert.deepEqual(request.getSnapshot().data, { turnover: 0, unavailableReason: null })
  const closed = request.load('2', '2', {})
  request.cancel()
  calls[4].resolve({ turnover: 456 })
  await closed
  assert.equal(request.getSnapshot().data, null)
})
test('서버 오류는 현재 결과를 비우고 재시도에서 복구한다', async () => {
  let fail = false
  const request = createTurnoverRequest(async () => { if (fail) throw new Error('서버 오류'); return { turnover: 2.5 } })
  await request.load()
  fail = true
  await request.load()
  assert.equal(request.getSnapshot().data, null)
  assert.equal(request.getSnapshot().error.message, '서버 오류')
  fail = false
  await request.load()
  assert.equal(request.getSnapshot().data.turnover, 2.5)
})
