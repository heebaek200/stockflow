import assert from 'node:assert/strict'
import test from 'node:test'
import { historyFilters, historyQuery, validateTrendRange } from '../src/pages/recommendations/recommendationReadState.js'
import { resolveStoreRoute, ownerAccessPath, storeAccessPath } from '../src/app/routes.js'
import { createTurnoverRequest } from '../src/pages/stores/turnoverState.js'

test('월 조회 기본·24개월·25개월·미래·역전·한쪽 누락 경계', () => {
  const validate = (fromMonth, toMonth) => validateTrendRange({ fromMonth, toMonth }, '2026-12')
  assert.equal(validate('', ''), null)
  assert.equal(validate('2025-01', '2026-12'), null)
  for (const range of [['2024-12','2026-12'], ['2026-12','2027-01'], ['2026-12','2026-11'], ['','2026-12'], ['2026-13','2026-12']]) assert.ok(validate(...range))
})
test('상세와 목록 URL이 큰 식별자·필터·페이지를 보존하고 점포·역할 접근 규칙을 따른다', () => {
  const filters = { itemId: '9007199254740993', fromDate: '2026-01-01', toDate: '2026-12-17', page: 2 }
  assert.deepEqual(historyFilters(historyQuery(filters)), filters)
  assert.equal(historyFilters('?page=-1').page, 0)
  const path = '/stores/21/recommendations/history/9007199254740993'
  assert.deepEqual(resolveStoreRoute(path), { storeId: '21', screen: 'recommendationHistory' })
  assert.equal(ownerAccessPath(path, { role: 'STAFF' }), '/account')
  assert.equal(storeAccessPath(path, '22'), '/stores')
})
test('재조회 시 결과를 제거하고 취소 후 늦은 성공과 실패를 폐기한다', async () => {
  for (const fail of [false, true]) {
    let finish
    const request = createTurnoverRequest(() => new Promise((resolve, reject) => { finish = () => fail ? reject(new Error('이전 오류')) : resolve('이전 결과') }))
    const work = request.load()
    assert.equal(request.getSnapshot().data, null)
    request.cancel(); finish(); await work
    assert.equal(request.getSnapshot().data, null)
    assert.equal(request.getSnapshot().error, null)
  }
})
