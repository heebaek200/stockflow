import { ApiError } from '../../api/ApiError.js'

const initial = {
  create: { storeId: '', loginId: '', displayName: '', password: '', canViewDashboard: false, canCorrectReceipt: false },
  reset: { newPassword: '' },
  password: { currentPassword: '', newPassword: '' },
  delete: {},
}

/** 계정 폼의 검증·중복 제출·오류·입력 보존을 관리한다. 입력은 메모리에만 둔다. */
export function createStaffAccountForm({ mode, storeIds = [], submit, onChanged,
  postprocessErrorMessage = '변경은 저장되었지만 후속 처리를 완료하지 못했습니다. 다시 확인해 주세요.',
}) {
  let state = { values: { ...initial[mode] }, pending: false, success: false }
  const listeners = new Set()
  const update = next => { state = { ...state, ...next }; listeners.forEach(listener => listener()) }
  function validate() {
    const values = state.values, errors = []
    const field = (name, message) => errors.push({ field: name, message })
    for (const [name, value] of Object.entries(values)) {
      if (typeof value === 'string' && !value.trim()) field(name, '필수 입력값입니다.')
    }
    if (mode === 'create') {
      if (!storeIds.some(id => String(id) === values.storeId)) field('storeId', '소유 점포를 선택해 주세요.')
      if ([...values.loginId].length > 64) field('loginId', '로그인 ID는 64자 이하여야 합니다.')
      if ([...values.displayName].length > 100) field('displayName', '이름은 100자 이하여야 합니다.')
    }
    const passwordField = mode === 'create' ? 'password' : 'newPassword'
    const password = values[passwordField]
    if (password !== undefined && ([...password].length < 8 || new TextEncoder().encode(password).length > 72)) {
      field(passwordField, '비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.')
    }
    if (errors.length) throw new ApiError(400, { code: 'VALIDATION_FAILED', message: '입력값을 확인해 주세요.', errors })
  }
  return {
    getSnapshot: () => state,
    subscribe(listener) { listeners.add(listener); return () => listeners.delete(listener) },
    change(field, value) {
      if (!state.pending && Object.hasOwn(initial[mode], field)) update({ values: { ...state.values, [field]: value }, success: false, error: undefined, refreshError: undefined })
    },
    async submit() {
      if (state.pending) return
      update({ pending: true, success: false, error: undefined, refreshError: undefined })
      try {
        validate()
        const body = mode === 'delete' ? undefined : { ...state.values, ...(mode === 'create' ? { storeId: Number(state.values.storeId) } : {}) }
        const result = await submit(body)
        const values = { ...state.values }
        if (mode === 'create') {
          values.storeId = ''
          values.loginId = ''
          values.displayName = ''
        }
        for (const key of ['password', 'newPassword', 'currentPassword']) {
          if (key in values) values[key] = ''
        }
        update({ success: true, values })
        try { await onChanged?.(result) }
        catch (error) { update({ refreshError: { message: postprocessErrorMessage, traceId: error.traceId } }) }
      } catch (failure) {
        let error = failure
        if (failure.code === 'STAFF_LOGIN_ID_DUPLICATE' || failure.code === 'CURRENT_PASSWORD_INVALID') {
          const name = failure.code === 'STAFF_LOGIN_ID_DUPLICATE' ? 'loginId' : 'currentPassword'
          error = new ApiError(failure.status, {
            code: failure.code, message: failure.message, traceId: failure.traceId,
            errors: [{ field: name, message: failure.message }],
          }, failure.retryAfter)
        }
        update({ error })
      } finally { update({ pending: false }) }
    },
  }
}
