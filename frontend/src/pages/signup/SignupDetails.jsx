import { TextField } from '../../components/forms/TextField.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'

/** 이메일 확인이 끝나면 입력할 수 있는 점주 이름과 비밀번호를 표시한다. */
export function SignupDetails({ errors }) {
  return (
    <>
      <StatusMessage kind="success">이메일을 확인했습니다.</StatusMessage>
      <TextField label="점주 이름" name="displayName" autoComplete="name" required maxLength={100}
        error={errors.displayName} />
      <TextField label="비밀번호" type="password" name="password" autoComplete="new-password" required
        error={errors.password} />
    </>
  )
}
