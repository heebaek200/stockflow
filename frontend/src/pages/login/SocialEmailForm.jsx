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
    <h2 className="text-xl font-semibold">가입 이메일 확인</h2>
    <StatusMessage>이메일을 확인하면 소셜 가입을 마칩니다. 새로고침하거나 이메일을 수정하면 다시 확인해야 합니다.</StatusMessage>
    <fieldset disabled={disabled || pending} className="grid gap-5">
      <EmailVerificationFields verification={verification} />
      {step === 'details' && <StatusMessage kind="success">이메일을 확인했습니다.</StatusMessage>}
      <FormError error={error} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit">{step === 'email' ? '확인 코드 받기' : step === 'code' ? '코드 확인' : '소셜 가입 완료'}</Button>
        {step === 'code' && <Button secondary onClick={sendCode}>다시 보내기</Button>}
      </div>
    </fieldset>
  </form>
}
