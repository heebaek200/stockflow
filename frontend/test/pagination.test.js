import assert from 'node:assert/strict'
import test from 'node:test'
import { MAX_PAGE, assertAllPagesAccessible, isMaxPage } from '../src/utils/pagination.js'

test('최대 페이지 직전과 최대 페이지를 구분한다', () => {
  assert.equal(isMaxPage(MAX_PAGE - 1), false)
  assert.equal(isMaxPage(MAX_PAGE), true)
  assert.equal(isMaxPage(BigInt(MAX_PAGE)), true)
})

test('전체 건수가 최대 페이지를 넘으면 불완전한 목록을 반환하지 않는다', () => {
  assert.doesNotThrow(() => assertAllPagesAccessible('429496740', 20))
  assert.throws(() => assertAllPagesAccessible('429496741', 20), /전체 목록을 불러올 수 없습니다/)
})
