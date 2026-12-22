import assert from 'node:assert/strict'
import test from 'node:test'
import { changeAssignment, assignmentFailure } from '../src/pages/staff/staffManagement.js'
import { fetchAllPages } from '../src/utils/pagination.js'
import { ownerAccessPath } from '../src/app/routes.js'

test('점원 관리 경로는 점주에게만 허용한다', () => {
  assert.equal(ownerAccessPath('/staff', { role: 'STAFF' }), '/account')
  assert.equal(ownerAccessPath('/staff', { role: 'OWNER' }), '/staff')
})

test('목록은 필터를 유지하면서 모든 페이지를 조회한다', async () => {
  const calls = []
  const items = await fetchAllPages(async query => {
    calls.push(query)
    return { items: [query.page], size: 1, totalElements: 2 }
  }, { storeId: '7' })
  assert.deepEqual(items, [0, 1])
  assert.deepEqual(calls.map(query => query.storeId), ['7', '7'])
})

test('변경 저장 뒤 재조회하며 재조회 실패는 저장 성공과 별도로 반환한다', async () => {
  const calls = []
  const result = await changeAssignment(() => { calls.push('저장') }, async () => { calls.push('조회'); throw Error('조회 실패') })
  assert.deepEqual(calls, ['저장', '조회'])
  assert.equal(result.saved, true)
  assert.match(result.refreshError.message, /저장.*목록/)
  assert.equal(result.error, undefined)
})

test('충돌·권한·만료·연결 실패는 성공 없이 재조회한다', async () => {
  for (const failure of [{ status: 409 }, { status: 403, code: 'ACCESS_DENIED' }, { status: 403, code: 'ENTITLEMENT_REQUIRED' }, { status: 0 }]) {
    let refreshed = 0
    const result = await changeAssignment(async () => { throw failure }, async () => { refreshed++ })
    assert.equal(result.saved, false)
    assert.equal(refreshed, 1)
    assert.equal(result.error.message, assignmentFailure(failure).message)
  }
  assert.match(assignmentFailure({ status: 409 }).message, /충돌/)
  assert.match(assignmentFailure({ status: 403 }).message, /권한/)
  assert.match(assignmentFailure({ code: 'ENTITLEMENT_REQUIRED' }).message, /이용권/)
})

test('변경 거절 뒤 재조회 실패도 별도로 안내한다', async () => {
  const result = await changeAssignment(async () => { throw { status: 409 } }, async () => { throw Error() })
  assert.equal(result.saved, false)
  assert.match(result.error.message, /충돌/)
  assert.match(result.refreshError.message, /최신 상태/)
})
