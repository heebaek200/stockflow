import { MOCK_VERIFICATION_CODE } from '../../../mocks/fixtures.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { SignupDetails } from './SignupDetails.jsx'

const submitLabels = { email: '확인 코드 받기', code: '코드 확인', details: '가입' }

/** 현재 가입 단계에 맞는 입력 항목을 표시하고 입력값을 가입 훅에 전달한다. */
export function SignupForm({ signup }) {
  const { email, verificationId, step, pending, error, changeEmail, sendCode, verifyCode, submitDetails } = signup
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
      <TextField label="이메일" type="email" name="email" autoComplete="email" required maxLength={254}
        value={email} error={fields.email} disabled={pending} onChange={event => changeEmail(event.target.value)} />
      {step === 'code' && (
        <>
          {import.meta.env.DEV && import.meta.env.MODE === 'mock' && (
            <StatusMessage>목 이메일 확인 코드 {MOCK_VERIFICATION_CODE}</StatusMessage>
          )}
          <TextField key={verificationId} label="이메일 확인 코드" name="code" inputMode="numeric" autoComplete="one-time-code"
            maxLength={6} pattern="[0-9]{6}" required error={fields.code} />
        </>
      )}
      {step === 'details' && <SignupDetails errors={fields} />}
      <FormError error={error} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={pending}>{submitLabels[step]}</Button>
        {step === 'code' && <Button secondary disabled={pending} onClick={sendCode}>다시 보내기</Button>}
      </div>
    </form>
  )
}
