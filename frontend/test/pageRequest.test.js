import assert from 'node:assert/strict'
import test from 'node:test'
import { createPageRequest } from '../src/async/createPageRequest.js'
import { MAX_PAGE, pageInfo } from '../src/utils/pagination.js'

test('공통 기본값과 실제 응답의 페이지 크기를 적용한다', async () => {
  const request = createPageRequest(async ({ page, size }) => {
    assert.deepEqual({ page, size }, { page: 0, size: 20 })
    return { items: ['row'], page, size: 10, totalElements: 11 }
  })
  await request.load({})
  assert.equal(request.getSnapshot().status, 'success')
  assert.equal(pageInfo(request.getSnapshot().data).totalPages, 2)
})

test('64비트 전체 건수를 보존하면서 API 상한에서 다음 이동을 막는다', () => {
  const totalElements = '9223372036854775807'
  const info = pageInfo({ page: MAX_PAGE, size: 100, totalElements })
  assert.equal(info.total, BigInt(totalElements))
  assert.equal(info.totalPages, MAX_PAGE + 1)
  assert.equal(info.hasNext, false)
  assert.equal(info.hasPrevious, true)
})

test('삭제로 범위를 벗어난 페이지를 최신 전체 건수로 한 번 보정하고 조건을 유지한다', async () => {
  const calls = []
  const request = createPageRequest(async ({ page, size, filters }) => {
    calls.push({ page, size, filters })
    return { items: page === 1 ? ['remaining'] : [], totalElements: 21 }
  })
  const filters = { itemId: '3' }
  await request.load({ page: 5, filters })
  assert.deepEqual(calls, [{ page: 5, size: 20, filters }, { page: 1, size: 20, filters }])
  assert.deepEqual(request.getSnapshot().data, { items: ['remaining'], page: 1, size: 20, totalElements: 21 })
})

test('보정 중에 페이지가 다시 사라지면 반복 요청 없이 오류를 표시하고 재시도한다', async () => {
  const calls = []
  const request = createPageRequest(async ({ page }) => {
    calls.push(page)
    return { items: [], totalElements: calls.length === 1 ? 21 : 0 }
  })
  await request.load({ page: 5 })
  assert.equal(request.getSnapshot().status, 'error')
  assert.deepEqual(calls, [5, 1])
  await request.load({ page: 5 })
  assert.deepEqual(calls, [5, 1, 5, 0])
  assert.equal(request.getSnapshot().status, 'empty')
  assert.equal(request.getSnapshot().data.page, 0)
})

test('이전 조회의 늦은 빈 응답은 보정 요청이나 현재 목록 교체를 일으키지 않는다', async () => {
  let finish
  const calls = []
  const request = createPageRequest(async ({ page, filters }) => {
    calls.push({ page, filters })
    if (filters === '이전 조건') return new Promise(resolve => { finish = resolve })
    return { items: ['current'], totalElements: 1 }
  })
  const previous = request.load({ page: 4, filters: '이전 조건' })
  await request.load({ filters: '현재 조건' })
  finish({ items: [], totalElements: 1 })
  assert.equal(await previous, undefined)
  assert.deepEqual(calls, [{ page: 4, filters: '이전 조건' }, { page: 0, filters: '현재 조건' }])
  assert.deepEqual(request.getSnapshot().data.items, ['current'])
})

test('허용 범위를 벗어난 크기는 API를 호출하지 않고 오류로 처리한다', async () => {
  let called = false
  const request = createPageRequest(() => { called = true })
  for (const size of [0, 101, 1.5]) {
    await request.load({ size })
    assert.equal(request.getSnapshot().status, 'error')
  }
  assert.equal(called, false)
})
