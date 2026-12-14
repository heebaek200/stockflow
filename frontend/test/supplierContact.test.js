import assert from 'node:assert/strict'
import test from 'node:test'
import { editSupplierContact, formatSupplierContact } from '../src/pages/purchase/supplierContact.js'
import { validateSupplier } from '../src/pages/purchase/purchaseForm.js'

test('휴대전화·서울·지역번호·인터넷 전화의 하이픈을 정리한다', () => {
  for (const [value, expected] of [
    ['01012345678', '010-1234-5678'], ['0111234567', '011-123-4567'],
    ['021234567', '02-123-4567'], ['0212345678', '02-1234-5678'],
    ['0311234567', '031-123-4567'], ['05112345678', '051-1234-5678'],
    ['07012345678', '070-1234-5678'], ['010 1234 5678', '010-1234-5678'],
    ['02-123-4567', '02-123-4567'],
  ]) assert.equal(formatSupplierContact(value), expected, value)
})
test('이메일·메모·다른 연락처는 제한하거나 숫자로 변환하지 않는다', () => {
  for (const value of ['', 'sales@test.com', '02-123-4567 내선 12', '+82 10 1234 5678', '카카오: supplier', '1588-1234', '123456789012345']) {
    assert.equal(formatSupplierContact(value), value)
  }
  assert.equal(validateSupplier({ name: '유통', contact: formatSupplierContact('') }).contact, null)
})
test('입력·붙여넣기 후 커서가 숫자 위치를 따라간다', () => {
  assert.deepEqual(editSupplierContact('', '01012345678', 11, 'insertFromPaste'), { value: '010-1234-5678', cursor: 13 })
  assert.deepEqual(editSupplierContact('010-1234-5678', '010-9234-5678', 5, 'insertText'), { value: '010-9234-5678', cursor: 5 })
})
test('하이픈 옆 Backspace·Delete와 전체 삭제가 동작한다', () => {
  assert.deepEqual(editSupplierContact('010-1234-5678', '0101234-5678', 3, 'deleteContentBackward'), { value: '011-234-5678', cursor: 2 })
  assert.deepEqual(editSupplierContact('010-1234-5678', '0101234-5678', 3, 'deleteContentForward'), { value: '010-234-5678', cursor: 3 })
  assert.deepEqual(editSupplierContact('010-1234-5678', '', 0, 'deleteContentBackward'), { value: '', cursor: 0 })
  assert.deepEqual(editSupplierContact('1588-1234', '15881234', 4, 'deleteContentBackward'), { value: '15881234', cursor: 4 })
})

test('전화번호 뒤 공백과 내선 메모의 순차 입력을 보존한다', () => {
  let value = '010-1234-5678'
  for (const character of ' 내선 12') {
    const next = value + character
    const edited = editSupplierContact(value, next, next.length, 'insertText')
    assert.equal(edited.value, next)
    assert.equal(edited.cursor, next.length)
    value = edited.value
  }
  assert.equal(value, '010-1234-5678 내선 12')
})

test('전화번호만 앞뒤 공백과 함께 붙여넣으면 공백 제거 후 포맷한다', () => {
  for (const raw of ['01012345678 ', ' 01012345678 ', '\t01012345678\n', ' 02-1234-5678 ']) {
    const result = editSupplierContact('', raw, raw.length, 'insertFromPaste')
    assert.equal(result.value, raw.includes('02-') ? '02-1234-5678' : '010-1234-5678')
    assert.equal(result.cursor, result.value.length)
    assert.equal(validateSupplier({ name: '유통', contact: result.value }).contact, result.value)
  }
})
