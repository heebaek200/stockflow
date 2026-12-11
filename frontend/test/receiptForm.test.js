import assert from 'node:assert/strict'
import test from 'node:test'
import { validateReceiptFilters, validateReceiptForm } from '../src/pages/receipts/receiptForm.js'

const receivedAt = '2024-02-29T09:05'
const validLine = { itemId: '7', quantity: '2' }

test('실입고 폼은 윤년의 입고 시각에 한국 오프셋을 붙이고 다품목 수량을 정확히 보존한다', () => {
  const items = [validLine, { itemId: '9007199254740993', quantity: '9223372036854775807' }]
  assert.deepEqual(validateReceiptForm({ receivedAt, items }), {
    receivedAt: '2024-02-29T09:05:00+09:00',
    items,
  })
})

test('실재하지 않는 입고 시각, 중복 품목과 범위 초과 수량에 해당하는 필드 오류를 함께 반환한다', () => {
  const items = [validLine, { itemId: '007', quantity: '9223372036854775808' }]
  assert.throws(() => validateReceiptForm({ receivedAt: '2023-02-29T09:05', items }), error => {
    assert.equal(error.code, 'VALIDATION_FAILED')
    assert.deepEqual(Object.keys(error.fields), ['receivedAt', 'items[1].quantity', 'items[1].itemId'])
    return true
  })
})

test('입고 수량은 0이나 음수, 소수, 지수 표기를 받지 않으며 한 품목 이상을 요구한다', () => {
  for (const quantity of ['0', '-1', '1.5', '1e2', '']) {
    assert.throws(() => validateReceiptForm({ receivedAt, items: [{ ...validLine, quantity }] }),
      error => Boolean(error.fields?.['items[0].quantity']))
  }
  assert.throws(() => validateReceiptForm({ receivedAt, items: [] }),
    error => Boolean(error.fields?.items))
})

test('이력 필터는 빈 조건을 생략하고 같은 시작일·종료일과 큰 품목 ID를 보존한다', () => {
  assert.deepEqual(validateReceiptFilters(), {})
  const sameDay = { fromDate: '2024-02-29', toDate: '2024-02-29', itemId: '9223372036854775807' }
  assert.deepEqual(validateReceiptFilters(sameDay), sameDay)
  assert.deepEqual(validateReceiptFilters({ toDate: '2024-02-29' }), { toDate: '2024-02-29' })
})

test('이력 필터는 뒤집힌 기간이나 실제로 존재하지 않는 날짜를 거절한다', () => {
  assert.throws(() => validateReceiptFilters({ fromDate: '2026-12-11', toDate: '2026-12-10' }),
    error => Boolean(error.fields?.toDate))
  assert.throws(() => validateReceiptFilters({ fromDate: '2026-04-31', itemId: '0' }),
    error => Boolean(error.fields?.fromDate && error.fields?.itemId))
})
