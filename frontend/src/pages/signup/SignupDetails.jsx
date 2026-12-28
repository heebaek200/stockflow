import { t } from '../../i18n/index.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'

/** 이메일 확인이 끝나면 입력할 수 있는 점주 이름과 비밀번호를 표시한다. */
export function SignupDetails({ errors }) {
  return (
    <>
      <StatusMessage kind="success">{t("socialemailform.emailVerified")}</StatusMessage>
      <TextField label={t("signupdetails.ownerName")} name="displayName" autoComplete="name" required maxLength={100}
        error={errors.displayName} />
      <TextField label={t("loginform.password")} type="password" name="password" autoComplete="new-password" required
        error={errors.password} />
    </>
  )
}
