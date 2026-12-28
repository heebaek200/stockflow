import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { EmailVerificationFields } from '../../components/forms/EmailVerificationFields.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { SignupDetails } from './SignupDetails.jsx'

const submitLabels = catalog({ email: fixed("socialemailform.getVerificationCode"), code: fixed("socialemailform.verifyCode"), details: fixed("signupform.signUp") })

/** 현재 가입 단계에 맞는 입력 항목을 표시하고 입력값을 가입 훅에 전달한다. */
export function SignupForm({ signup }) {
  const { step, pending, error, sendCode, verifyCode, submitDetails } = signup
  const fields = error?.fields ?? {}

  function submit(event) {
    event.preventDefault()
    const values = new FormData(event.currentTarget)
    if (step === 'code') return verifyCode(values.get('code'))
    if (step === 'details') return submitDetails(values.get('displayName'), values.get('password'))
    return sendCode()
  }

  return (
    <form onSubmit={submit} className="entry-form">
      <EmailVerificationFields verification={signup} />
      {step === 'details' && <SignupDetails errors={fields} />}
      <FormError error={error} />
      <div className="auth-submit">
        <Button type="submit" disabled={pending}>{submitLabels[step]}</Button>
        {step === 'code' && <Button secondary disabled={pending} onClick={sendCode}>{t("socialemailform.resend")}</Button>}
      </div>
    </form>
  )
}
