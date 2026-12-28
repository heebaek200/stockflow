import { t } from '../../i18n/index.js'
import { ApiError } from '../../api/ApiError.js'

const initial = {
  create: { storeId: '', loginId: '', displayName: '', password: '', canViewDashboard: false, canCorrectReceipt: false },
  reset: { newPassword: '' },
  password: { currentPassword: '', newPassword: '' },
  delete: {},
}

/** 계정 폼의 검증·중복 제출·오류·입력 보존을 관리한다. 입력은 메모리에만 둔다. */
export function createStaffAccountForm({ mode, storeIds = [], submit, onChanged,
  postprocessErrorMessage = t("staffaccountform.changesSavedButFollowUpProcessingFailedPleaseCheck"),
}) {
  let state = { values: { ...initial[mode] }, pending: false, success: false }
  const listeners = new Set()
  const update = next => { state = { ...state, ...next }; listeners.forEach(listener => listener()) }
  function validate() {
    const values = state.values, errors = []
    const field = (name, message) => errors.push({ field: name, message })
    for (const [name, value] of Object.entries(values)) {
      if (typeof value === 'string' && !value.trim()) field(name, t("recommendationrequest.thisFieldIsRequired"))
    }
    if (mode === 'create') {
      if (!storeIds.some(id => String(id) === values.storeId)) field('storeId', t("staffaccountform.selectAStoreYouOwn"))
      if ([...values.loginId].length > 64) field('loginId', t("staffaccountform.loginIdMustNotExceed64Characters"))
      if ([...values.displayName].length > 100) field('displayName', t("staffaccountform.nameMustNotExceed100Characters"))
    }
    const passwordField = mode === 'create' ? 'password' : 'newPassword'
    const password = values[passwordField]
    if (password !== undefined && ([...password].length < 8 || new TextEncoder().encode(password).length > 72)) {
      field(passwordField, t("usesignup.passwordMustBeAtLeast8CharactersAndAt"))
    }
    if (errors.length) throw new ApiError(400, { code: 'VALIDATION_FAILED', message: t("inventoryentry.pleaseCheckTheInputValues"), messageKey: "inventoryentry.pleaseCheckTheInputValues", errors })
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
        for (const key of ['password', 'newPassword', 'currentPassword']) if (key in values) values[key] = ''
        update({ success: true, values })
        try { await onChanged?.(result) }
        catch { update({ refreshError: new Error(postprocessErrorMessage) }) }
      } catch (failure) {
        let error = failure
        if (failure.code === 'STAFF_LOGIN_ID_DUPLICATE' || failure.code === 'CURRENT_PASSWORD_INVALID') {
          const name = failure.code === 'STAFF_LOGIN_ID_DUPLICATE' ? 'loginId' : 'currentPassword'
          error = new ApiError(failure.status, { code: failure.code, message: failure.message, errors: [{ field: name, message: failure.message }] })
        }
        update({ error })
      } finally { update({ pending: false }) }
    },
  }
}
