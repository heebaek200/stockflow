import assert from 'node:assert/strict'
import test from 'node:test'
import { createStaffAccountForm } from '../src/pages/staff/staffAccountForm.js'
import { ApiError } from '../src/api/ApiError.js'

const details = { storeId: '7', loginId: 'staff-id', displayName: '점원', password: 'valid-password', canViewDashboard: true, canCorrectReceipt: false }
function form(options = {}) {
  const result = createStaffAccountForm({ mode: 'create', storeIds: [7], ...options })
  for (const [field, value] of Object.entries(details)) result.change(field, value)
  return result
}

function assertCreateInputsCleared(editor) {
  const { storeId, loginId, displayName, password } = editor.getSnapshot().values
  assert.deepEqual({ storeId, loginId, displayName, password },
    { storeId: '', loginId: '', displayName: '', password: '' })
}

test('생성은 소유 점포와 독립 권한을 전송하고 성공 후 입력을 비우고 목록을 갱신한다', async () => {
  let received, changed
  const editor = form({ submit: async body => { received = body; return { id: 9 } }, onChanged: result => { changed = result } })
  await editor.submit()
  assert.deepEqual(received, { ...details, storeId: 7 })
  assert.deepEqual(changed, { id: 9 })
  assert.equal(editor.getSnapshot().success, true)
  assertCreateInputsCleared(editor)
})

test('중복 ID·필드·권한·연결 오류는 성공 표시나 목록 갱신 없이 입력을 보존한다', async () => {
  for (const failure of [new ApiError(409, { code: 'STAFF_LOGIN_ID_DUPLICATE', message: '이미 사용 중인 점원 로그인 ID입니다.' }), new ApiError(400, { errors: [{ field: 'displayName', message: '이름 확인' }] }), new ApiError(403, { code: 'ACCESS_DENIED' }), new ApiError(0, { message: '연결 실패' })]) {
    let changed = false
    const editor = form({ submit: async () => { throw failure }, onChanged: () => { changed = true } })
    await editor.submit()
    assert.equal(editor.getSnapshot().success, false)
    assert.deepEqual(editor.getSnapshot().values, details)
    assert.equal(changed, false)
    assert.ok(editor.getSnapshot().error)
    if (failure.code === 'STAFF_LOGIN_ID_DUPLICATE') assert.ok(editor.getSnapshot().error.fields.loginId)
  }
})

test('소유하지 않은 점포와 빈 필드 및 비밀번호의 문자·바이트 경계는 전송 전에 거절한다', async () => {
  for (const [field, value] of [['storeId', '8'], ['loginId', ' '], ['displayName', ''], ['password', '😀'.repeat(7)], ['password', '가'.repeat(25)]]) {
    let submitted = false
    const editor = form({ submit: async () => { submitted = true } })
    editor.change(field, value)
    await editor.submit()
    assert.equal(submitted, false)
    assert.ok(editor.getSnapshot().error.fields[field])
    assert.equal(editor.getSnapshot().values[field], value)
  }
  for (const password of ['😀'.repeat(8), '가'.repeat(24)]) {
    const editor = form({ submit: async () => ({ id: 1 }), onChanged: () => {} })
    editor.change('password', password)
    await editor.submit()
    assert.equal(editor.getSnapshot().success, true)
  }
})

test('요청 중 중복 제출은 한 번만 실행하고 목록 갱신 실패는 저장 실패와 구분한다', async () => {
  let complete, calls = 0
  const editor = form({ submit: () => { calls++; return new Promise(resolve => { complete = resolve }) }, onChanged: async () => { throw new Error('목록 조회 실패') } })
  const first = editor.submit()
  await editor.submit()
  assert.equal(calls, 1)
  assert.deepEqual(editor.getSnapshot().values, details)
  complete({ id: 9 })
  await first
  // 계정은 생성됐으므로 목록 갱신 실패 시에도 이전 입력을 복원하지 않는다.
  assertCreateInputsCleared(editor)
  assert.equal(editor.getSnapshot().success, true)
  assert.ok(editor.getSnapshot().refreshError)
  assert.equal(editor.getSnapshot().error, undefined)
})

test('본인 비밀번호 변경 후처리 실패는 목록 조회 오류와 구분하고 저장 성공을 유지한다', async () => {
  const editor = createStaffAccountForm({ mode: 'password', submit: async () => '종료 대상 세대',
    onChanged: async () => { throw new Error('로그인 종료 실패') },
    postprocessErrorMessage: '비밀번호는 변경되었지만 재로그인 처리를 완료하지 못했습니다.',
  })
  editor.change('currentPassword', 'old-password')
  editor.change('newPassword', 'new-password')
  await editor.submit()
  assert.equal(editor.getSnapshot().success, true)
  assert.equal(editor.getSnapshot().error, undefined)
  assert.equal(editor.getSnapshot().refreshError.message, '비밀번호는 변경되었지만 재로그인 처리를 완료하지 못했습니다.')
  assert.equal(editor.getSnapshot().values.newPassword, '')
})

test('현재 비밀번호 오류는 입력을 유지하고 정상 변경·재설정·삭제는 성공 후 콜백을 실행한다', async () => {
  const editor = createStaffAccountForm({ mode: 'password', submit: async () => { throw new ApiError(400, { code: 'CURRENT_PASSWORD_INVALID', message: '현재 비밀번호를 확인해 주세요.' }) } })
  editor.change('currentPassword', 'wrong')
  editor.change('newPassword', 'new-password')
  await editor.submit()
  assert.equal(editor.getSnapshot().values.currentPassword, 'wrong')
  assert.ok(editor.getSnapshot().error.fields.currentPassword)
  for (const mode of ['password', 'reset', 'delete']) {
    let changed = 0, payload
    const action = createStaffAccountForm({ mode, submit: async body => { payload = body }, onChanged: () => { changed++ } })
    if (mode === 'password') action.change('currentPassword', 'old-password')
    if (mode !== 'delete') action.change('newPassword', 'new-password')
    await action.submit()
    assert.equal(changed, 1)
    assert.equal(action.getSnapshot().success, true)
    assert.deepEqual(payload, mode === 'delete' ? undefined : mode === 'reset' ? { newPassword: 'new-password' } : { currentPassword: 'old-password', newPassword: 'new-password' })
  }
})
