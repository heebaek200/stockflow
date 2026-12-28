import { t } from '../../i18n/index.js'
import { completeSocial } from '../../auth/session.js'
import { useEmailVerification } from '../../hooks/useEmailVerification.js'
import { EmailVerificationFields } from '../../components/forms/EmailVerificationFields.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { Button } from '../../components/ui/Button.jsx'

/** 소셜 제공자가 주지 않은 이메일만 확인하며 직접 가입의 이름·비밀번호는 요구하지 않는다. */
export function SocialEmailForm({ id, disabled }) {
  const verification = useEmailVerification()
  const { step, pending, error, sendCode, verifyCode } = verification
  function submit(event) {
    event.preventDefault()
    if (step === 'email') return sendCode()
    if (step === 'code') return verifyCode(new FormData(event.currentTarget).get('code'))
    return verification.submit(proof => completeSocial(id, proof))
  }
  return <form className="panel" onSubmit={submit}>
    <h2 className="text-xl font-semibold">{t("socialemailform.verifySignupEmail")}</h2>
    <StatusMessage>{t("socialemailform.verifyEmailToFinishSocialSignupRefreshingOrEditing")}</StatusMessage>
    <fieldset disabled={disabled || pending} className="grid gap-5">
      <EmailVerificationFields verification={verification} />
      {step === 'details' && <StatusMessage kind="success">{t("socialemailform.emailVerified")}</StatusMessage>}
      <FormError error={error} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit">{step === 'email' ? t("socialemailform.getVerificationCode") : step === 'code' ? t("socialemailform.verifyCode") : t("socialemailform.finishSocialSignup")}</Button>
        {step === 'code' && <Button secondary onClick={sendCode}>{t("socialemailform.resend")}</Button>}
      </div>
    </fieldset>
  </form>
}
