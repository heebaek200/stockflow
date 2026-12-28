import assert from 'node:assert/strict'
import test from 'node:test'
import {
  canChangePurchase, canTransferRecommendation, createRecommendationTransfer, recommendationTransferError,
  referenceOptions, validateOrder, validateSupplier,
} from '../src/pages/purchase/purchaseForm.js'

test('원두 5,600g과 기준 단위별 양수 추천만 발주로 전달할 수 있다', () => {
  const result = { itemId: '2', recommendedQuantity: 5600, unit: 'G' }
  assert.equal(canTransferRecommendation(result), true)
  for (const unit of ['EA', 'G', 'ML']) {
    assert.equal(canTransferRecommendation({ ...result, unit, recommendedQuantity: '9223372036854775807' }), true)
  }
  assert.equal(canTransferRecommendation(null), false)
  for (const recommendedQuantity of [undefined, null, 0, '0', '-1', '1.5', '9223372036854775808']) {
    assert.equal(canTransferRecommendation({ ...result, recommendedQuantity }), false)
  }
  for (const itemId of [undefined, null, 0, '9223372036854775808']) {
    assert.equal(canTransferRecommendation({ ...result, itemId }), false)
  }
  for (const unit of [undefined, null, 'KG']) {
    assert.equal(canTransferRecommendation({ ...result, unit }), false)
  }
})

test('추천 전달값은 식별자와 기준 단위 수량만 보존하고 예정 입고일은 제외한다', () => {
  const result = { id: 8, itemId: '9007199254740993', recommendedQuantity: '9223372036854775807',
    unit: 'G', expectedReceiptOn: '2026-12-31', calculation: {} }
  assert.deepEqual(createRecommendationTransfer(result, 1, 4), {
    accountId: '4', storeId: '1', itemId: '9007199254740993', recommendedQuantity: '9223372036854775807', unit: 'G',
  })
  for (const recommendedQuantity of [0, null]) {
    assert.equal(createRecommendationTransfer({ ...result, recommendedQuantity }, 1, 4), null)
  }
})

test('추천 점포·활성 품목·기준 단위와 발주 권한을 확인하고 불일치 사유를 구분한다', () => {
  const recommendation = createRecommendationTransfer({ itemId: 2, recommendedQuantity: 5600, unit: 'G' }, 1, 4)
  const owner = { accountId: 4, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
  const item = { id: 2, baseUnit: 'G' }
  assert.equal(recommendationTransferError(recommendation, 1, owner, item), null)
  assert.match(recommendationTransferError(recommendation, 1, { ...owner, accountId: 5 }, item), /계정/)
  for (const missing of [null, undefined, {}]) {
    assert.match(recommendationTransferError(missing, 1, owner, item), /추천 결과/)
  }
  assert.match(recommendationTransferError(recommendation, 3, owner, item), /점포/)
  for (const account of [null, { ...owner, role: 'STAFF' }, { role: 'OWNER', ownerContext: { entitlementState: 'INACTIVE' } }]) {
    assert.match(recommendationTransferError(recommendation, 1, account, item), /권한/)
  }
  for (const recommendedQuantity of [null, '0']) {
    assert.match(recommendationTransferError({ ...recommendation, recommendedQuantity }, 1, owner, item), /추천 결과/)
  }
  for (const unavailable of [null, { ...item, id: 3 }]) {
    assert.match(recommendationTransferError(recommendation, 1, owner, unavailable), /품목/)
  }
  assert.match(recommendationTransferError(recommendation, 1, owner, { ...item, baseUnit: 'ML' }), /기준 단위/)
})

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

