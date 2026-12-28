import { t } from '../../i18n/index.js'
import { MOCK_VERIFICATION_CODE } from '../../../mocks/fixtures.js'
import { TextField } from './TextField.jsx'
import { StatusMessage } from '../ui/StatusMessage.jsx'

/** 직접 가입과 이메일 미제공 소셜 가입에서 같은 이메일 확인 입력을 사용한다. */
export function EmailVerificationFields({ verification }) {
  const { email, verificationId, step, pending, error, changeEmail } = verification
  const fields = error?.fields ?? {}
  return <>
    <TextField label={t("emailverificationfields.email")} type="email" name="email" autoComplete="email" required maxLength={254}
      value={email} error={fields.email} disabled={pending} onChange={event => changeEmail(event.target.value)} />
    {step === 'code' && <>
      {import.meta.env.DEV && import.meta.env.MODE === 'mock' && (
        <StatusMessage>{t("emailverificationfields.mockEmailVerificationCode") + " "}{MOCK_VERIFICATION_CODE}</StatusMessage>
      )}
      <TextField key={verificationId} label={t("emailverificationfields.emailVerificationCode")} name="code" inputMode="numeric" autoComplete="one-time-code"
        maxLength={6} pattern="[0-9]{6}" required error={fields.code} />
    </>}
  </>
}
