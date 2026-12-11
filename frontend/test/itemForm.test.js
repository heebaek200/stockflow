import assert from 'node:assert/strict'
import test from 'node:test'
import { itemFormValues, validateInitialStock, validateItemForm } from '../src/pages/items/itemForm.js'

const item = { name: '원두', itemKind: 'INGREDIENT', baseUnit: 'G' }

test('품목 등록에서 단가와 임계값을 생략해도 필수 nullable 필드는 모두 포함한다', () => {
  const values = { ...itemFormValues(item), name: ' 원두 ' }
  assert.deepEqual(validateItemForm(values), {
    ...item, defaultSaleUnitPrice: null, shortageThreshold: null, overstockThreshold: null,
  })
})

test('품목 수정에서 단가 0과 기존 임계값을 보존한다', () => {
  const values = itemFormValues({ ...item, defaultSaleUnitPrice: 0, shortageThreshold: 5, overstockThreshold: 30 })
  assert.deepEqual(validateItemForm({ ...values, name: '새 원두' }), {
    ...item, name: '새 원두', defaultSaleUnitPrice: '0', shortageThreshold: '5', overstockThreshold: '30',
  })
})

test('품목명·유형·단위·임계값 오류는 대응하는 입력 필드에 연결한다', () => {
  assert.throws(() => validateItemForm({
    ...itemFormValues(), shortageThreshold: '9', overstockThreshold: '5',
  }), error => {
    assert.equal(error.code, 'VALIDATION_FAILED')
    assert.deepEqual(Object.keys(error.fields), ['name', 'itemKind', 'baseUnit', 'shortageThreshold'])
    return true
  })
})

test('초기 수량 0과 64비트 최대 정수를 보존하고 범위 밖 입력을 거절한다', () => {
  assert.equal(validateInitialStock('0'), '0')
  assert.equal(validateInitialStock('9223372036854775807'), '9223372036854775807')
  for (const value of ['', '-1', '1.5', '1e3', '9223372036854775808']) {
    assert.throws(() => validateInitialStock(value), error => {
      assert.equal(error.code, 'VALIDATION_FAILED')
      assert.ok(error.fields.quantity)
      return true
    })
  }
})

test('정확히 표현된 큰 정수는 유지하고 이미 반올림된 API 숫자는 거절한다', () => {
  const values = itemFormValues({ ...item, defaultSaleUnitPrice: '9007199254740993' })
  assert.equal(validateItemForm(values).defaultSaleUnitPrice, '9007199254740993')
  assert.throws(() => itemFormValues({ ...item, defaultSaleUnitPrice: Number('9007199254740993') }),
    /정확히 읽을 수 없습니다/)
})
