import assert from 'node:assert/strict'
import test from 'node:test'
import { canChangePurchase, referenceOptions, validateOrder, validateSupplier } from '../src/pages/purchase/purchaseForm.js'

test('거래처 필수 nullable 연락처와 문자열 길이를 검증한다', () => {
  assert.deepEqual(validateSupplier({ name: ' 유통 ', contact: ' ' }), { name: '유통', contact: null })
  assert.throws(() => validateSupplier({ name: ' ', contact: '' }), error => Boolean(error.fields.name))
  assert.throws(() => validateSupplier({ name: '유통', contact: '가'.repeat(256) }), error => Boolean(error.fields.contact))
})
test('다품목 발주는 중복·수량·실제 날짜·선택 대상을 검증한다', () => {
  const suppliers = [{ id: 1 }], items = [{ id: 2 }, { id: 3 }]
  const values = { supplierId: '1', orderedOn: '2026-12-11', items: [{ itemId: '2', quantity: '9223372036854775807' }, { itemId: '3', quantity: '1' }] }
  assert.deepEqual(validateOrder(values, suppliers, items), values)
  for (const quantity of ['0', '-1', '1.5', '1e2', '9223372036854775808']) {
    assert.throws(() => validateOrder({ ...values, items: [{ itemId: '2', quantity }] }, suppliers, items), error => Boolean(error.fields['items[0].quantity']))
  }
  assert.throws(() => validateOrder({ ...values, items: [values.items[0], values.items[0]] }, suppliers, items), error => Boolean(error.fields['items[1].itemId']))
  assert.throws(() => validateOrder({ ...values, orderedOn: '2026-02-30' }, suppliers, items), error => Boolean(error.fields.orderedOn))
  assert.throws(() => validateOrder(values, [], items), error => Boolean(error.fields.supplierId))
})
test('기존 비활성 참조만 수정 선택지에 보존하고 활성 참조를 중복하지 않는다', () => {
  assert.deepEqual(referenceOptions([{ id: 1, name: '활성' }], [{ id: 1, name: '과거' }, { id: 2, name: '삭제됨' }]),
    [{ id: 1, name: '활성' }, { id: 2, name: '삭제됨', inactive: true }])
  assert.deepEqual(referenceOptions([]), [])
})
test('유효 이용권 점주만 변경할 수 있다', () => {
  for (const state of ['EXPIRED', 'NOT_PURCHASED', undefined]) assert.equal(canChangePurchase({ role: 'OWNER', ownerContext: { entitlementState: state } }), false)
  assert.equal(canChangePurchase({ role: 'STAFF', ownerContext: { entitlementState: 'ACTIVE' } }), false)
  assert.equal(canChangePurchase({ role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }), true)
})

test('앞에 0이 있는 큰 수량도 JSON 정수로 전송할 수 있게 정규화한다', () => {
  const result = validateOrder({ supplierId: '1', orderedOn: '2026-12-11', items: [{ itemId: '2', quantity: '009223372036854775807' }] }, [{ id: 1 }], [{ id: 2 }])
  assert.equal(result.items[0].quantity, '9223372036854775807')
})

