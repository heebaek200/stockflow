import test from 'node:test'
import assert from 'node:assert/strict'
import { ApiError } from '../src/api/ApiError.js'

test('기존 오류 계약과 최상위·필드별 번역 메타데이터를 보존한다', () => {
  const error = new ApiError(400, {
    code: 'VALIDATION_FAILED', message: '입력값을 확인해 주세요.', traceId: 'trace',
    messageKey: 'validation.checkInput', messageArgs: {},
    errors: [{ field: 'preferredLanguage', code: 'INVALID_VALUE', message: '지원하는 언어를 선택해 주세요.',
      messageKey: 'account.language.unsupported', messageArgs: {} }],
  }, 5)
  assert.equal(error.status, 400)
  assert.equal(error.code, 'VALIDATION_FAILED')
  assert.equal(error.message, '입력값을 확인해 주세요.')
  assert.equal(error.traceId, 'trace')
  assert.equal(error.retryAfter, 5)
  assert.equal(error.messageKey, 'validation.checkInput')
  assert.deepEqual(error.messageArgs, {})
  assert.deepEqual(error.fields, { preferredLanguage: '지원하는 언어를 선택해 주세요.' })
  assert.equal(error.errors[0].code, 'INVALID_VALUE')
  assert.equal(error.errors[0].messageKey, 'account.language.unsupported')
  assert.deepEqual(error.errors[0].messageArgs, {})
})

test('메타데이터가 없거나 잘못된 기존 응답도 원래 메시지로 처리한다', () => {
  const error = new ApiError(400, {
    message: '기존 안내', messageKey: null, messageArgs: [],
    errors: [null, { field: 'name', code: 'REQUIRED', message: '기존 필드 안내' }],
  })
  assert.equal(error.message, '기존 안내')
  assert.equal(error.messageKey, undefined)
  assert.deepEqual(error.messageArgs, {})
  assert.deepEqual(error.fields, { name: '기존 필드 안내' })
  assert.equal(error.errors[0].code, 'REQUIRED')
})
