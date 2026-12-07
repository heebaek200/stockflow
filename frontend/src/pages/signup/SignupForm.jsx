import { FormError } from '../../components/forms/FormError.jsx'
import { EmailVerificationFields } from '../../components/forms/EmailVerificationFields.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { SignupDetails } from './SignupDetails.jsx'

const submitLabels = { email: '확인 코드 받기', code: '코드 확인', details: '가입' }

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
    <form onSubmit={submit} className="panel">
      <EmailVerificationFields verification={signup} />
      {step === 'details' && <SignupDetails errors={fields} />}
      <FormError error={error} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={pending}>{submitLabels[step]}</Button>
        {step === 'code' && <Button secondary disabled={pending} onClick={sendCode}>다시 보내기</Button>}
      </div>
    </form>
  )
}
