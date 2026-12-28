import { EntryCard } from '../inventory/EntryLayout.jsx'
import { changeStaffPassword } from '../../api/staffApi.js'
import { changeOwnerPassword, clearOwnerPasswordNotice, requireReauthentication } from '../../auth/session.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useStaffAccountForm } from '../staff/useStaffAccountForm.js'
import { routes } from '../../app/routes.js'

/** 가입 방식과 역할에 맞는 본인 비밀번호 변경을 제공한다. */
export function AccountPasswordPage({ account }) {
  const staff = account?.role === 'STAFF'
  if (!staff && !(account?.role === 'OWNER' && account.ownerContext?.canChangePassword)) {
    return <StatusMessage error>소셜 가입 계정은 기존 소셜 로그인으로 이용해 주세요.</StatusMessage>
  }
  return <PasswordForm staff={staff} />
}

function PasswordForm({ staff }) {
  const form = useStaffAccountForm({ mode: 'password', submit: staff ? changeStaffPassword : changeOwnerPassword,
    onChanged: staff ? requireReauthentication : undefined,
    postprocessErrorMessage: '비밀번호는 변경되었지만 재로그인 처리를 완료하지 못했습니다. 로그인 화면에서 다시 확인해 주세요.',
  })
  function submit(event) {
    event.preventDefault()
    if (form.pending) return
    if (!staff) clearOwnerPasswordNotice()
    void form.submit()
  }

  return (
    <section className="management-page">
      <h1 className="page-title">비밀번호 변경</h1>
      <EntryCard heading={staff ? '점원 비밀번호' : '점주 비밀번호'} icon="lock">
        <p className="management-hint">{staff
          ? '변경 후 모든 기존 로그인이 종료됩니다. 새 비밀번호로 다시 로그인해 주세요.'
          : '변경 후 다른 기기에서 다시 로그인해야 합니다. 현재 브라우저에서는 계속 이용할 수 있습니다.'}</p>
        <form className="entry-form" onSubmit={submit}>
          <fieldset disabled={form.pending} className="entry-form">
            {[['currentPassword', '현재 비밀번호', 'current-password'], ['newPassword', '새 비밀번호', 'new-password']].map(([name, label, autoComplete]) => (
              <TextField key={name} label={label} name={name} type="password" autoComplete={autoComplete} required
                value={form.values[name]} onChange={event => form.change(name, event.target.value)} error={form.error?.fields?.[name]} />
            ))}
            <p className="management-hint">새 비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.</p>
            <div className="management-actions">
              <a className="action action-secondary" href={routes.account}>취소</a>
              <Button type="submit" disabled={form.pending}>{form.pending ? '변경 중…' : '비밀번호 변경'}</Button>
            </div>
          </fieldset>
          <FormError error={form.error} />
          <FormError error={form.refreshError} />
          {form.refreshError && <a href={routes.login} className="text-accent underline">로그인 화면으로 이동</a>}
        </form>
      </EntryCard>
    </section>
  )
}
