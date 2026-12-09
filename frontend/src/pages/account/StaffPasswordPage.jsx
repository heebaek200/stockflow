import { changeStaffPassword } from '../../api/staffApi.js'
import { requireReauthentication } from '../../auth/session.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useStaffAccountForm } from '../staff/useStaffAccountForm.js'
import { routes } from '../../app/routes.js'

/** 점원 본인의 비밀번호 변경만 제공하고 성공 후 공통 인증 흐름으로 재로그인한다. */
export function StaffPasswordPage({ account }) {
  if (account?.role !== 'STAFF') return <StatusMessage error>점원 본인만 비밀번호를 변경할 수 있습니다.</StatusMessage>
  return <PasswordForm />
}

function PasswordForm() {
  const form = useStaffAccountForm({ mode: 'password', submit: changeStaffPassword,
    onChanged: requireReauthentication,
    postprocessErrorMessage: '비밀번호는 변경되었지만 재로그인 처리를 완료하지 못했습니다. 로그인 화면에서 다시 확인해 주세요.',
  })
  return (
    <section className="space-y-6">
      <h1 className="page-title">비밀번호 변경</h1>
      <p>변경 후 모든 기존 로그인이 종료됩니다. 새 비밀번호로 다시 로그인해 주세요.</p>
      <form className="panel" onSubmit={event => { event.preventDefault(); void form.submit() }}>
        <fieldset disabled={form.pending} className="grid gap-5">
          {[['currentPassword', '현재 비밀번호', 'current-password'], ['newPassword', '새 비밀번호', 'new-password']].map(([name, label, autoComplete]) => (
            <TextField key={name} label={label} name={name} type="password" autoComplete={autoComplete} required
              value={form.values[name]} onChange={event => form.change(name, event.target.value)} error={form.error?.fields?.[name]} />
          ))}
          <p className="text-sm text-[#496452]">새 비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.</p>
          <Button type="submit" disabled={form.pending}>{form.pending ? '변경 중…' : '비밀번호 변경'}</Button>
        </fieldset>
        <FormError error={form.error} />
        <FormError error={form.refreshError} />
        {form.refreshError && <a href={routes.login} className="text-[#204d35] underline">로그인 화면으로 이동</a>}
      </form>
    </section>
  )
}
