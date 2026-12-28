import { t } from '../../i18n/index.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'

/** 점주 이메일 또는 점원 로그인 ID와 비밀번호를 받아 로그인 요청에 전달한다. */
export function LoginForm({ role, pending, error, onLogin, credentials }) {
  const owner = role === 'owner'
  const identity = owner ? 'email' : 'loginId'

  function submit(event) {
    event.preventDefault()
    onLogin(Object.fromEntries(new FormData(event.currentTarget)))
  }

  return (
    <form onSubmit={submit} className="grid gap-5">
      <TextField label={owner ? t("emailverificationfields.email") : t("loginform.loginId")} name={identity}
        defaultValue={credentials?.[identity] || ''}
        type={owner ? 'email' : 'text'} autoComplete="username" required maxLength={owner ? 254 : 64}
        error={error?.fields?.[identity]} />
      <TextField label={t("loginform.password")} name="password" type="password" autoComplete="current-password" required
        defaultValue={credentials?.password || ''}
        error={error?.fields?.password} />
      <FormError error={error} />
      <Button type="submit" disabled={pending}>{t("layoutnavigation.signIn")}</Button>
    </form>
  )
}
