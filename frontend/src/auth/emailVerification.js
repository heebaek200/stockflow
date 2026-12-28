import { t } from '../i18n/index.js'
import { ApiError } from '../api/ApiError.js'
import { confirmVerification, sendVerification } from '../api/authApi.js'

/** 직접 가입과 소셜 가입의 이메일 확인 상태를 메모리에서만 관리한다. */
export function createEmailVerification() {
  let state = { email: '', verificationId: '', verificationToken: '', step: 'email', pending: false }
  let revision = 0
  const listeners = new Set()
  const update = next => {
    state = { ...state, ...next }
    state.step = state.verificationToken ? 'details' : state.verificationId ? 'code' : 'email'
    listeners.forEach(listener => listener())
  }
  const clearProof = () => ({ verificationId: '', verificationToken: '', proofExpiresAt: undefined })
  async function run(action, resetInvalidProof = false) {
    if (state.pending) return
    const observed = revision
    update({ pending: true, error: undefined })
    try {
      await action(next => { if (revision === observed) update(next) })
    } catch (error) {
      if (revision === observed) update({ error,
        ...(resetInvalidProof && error.code === 'EMAIL_VERIFICATION_INVALID' ? clearProof() : {}) })
    } finally {
      if (revision === observed) update({ pending: false })
    }
  }
  return {
    getSnapshot: () => state,
    subscribe(listener) { listeners.add(listener); return () => listeners.delete(listener) },
    changeEmail(email) {
      revision++
      update({ email, ...clearProof(), pending: false, error: undefined })
    },
    sendCode() {
      const email = state.email
      return run(async commit => {
        const result = await sendVerification(email)
        commit({ ...clearProof(), verificationId: result.verificationId })
      })
    },
    verifyCode(code) {
      const id = state.verificationId
      return run(async commit => {
        const result = await confirmVerification(id, code)
        commit({ verificationToken: result.verificationToken, proofExpiresAt: Date.now() + 10 * 60 * 1000 })
      })
    },
    submit(action) {
      const { email, verificationToken, proofExpiresAt } = state
      return run(async () => {
        if (!verificationToken || proofExpiresAt <= Date.now()) {
          throw new ApiError(400, { code: 'EMAIL_VERIFICATION_INVALID', message: t("emailverification.pleaseVerifyYourEmailAgain"), messageKey: "emailverification.pleaseVerifyYourEmailAgain" })
        }
        await action({ email, verificationToken })
      }, true)
    },
  }
}
