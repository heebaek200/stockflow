import { t } from '../../i18n/index.js'
import { EntryCard } from '../inventory/EntryLayout.jsx'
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
  if (account?.role !== 'STAFF') return <StatusMessage error>{t("staffpasswordpage.onlyStaffCanChangeTheirOwnPassword")}</StatusMessage>
  return <PasswordForm />
}

function PasswordForm() {
  const form = useStaffAccountForm({ mode: 'password', submit: changeStaffPassword,
    onChanged: requireReauthentication,
    postprocessErrorMessage: t("staffpasswordpage.passwordChangedButSignInResetCouldNotBe"),
  })
  return (
    <section className="management-page">
      <h1 className="page-title">{t("accountsummary.changePassword")}</h1>
      <EntryCard heading={t("staffpasswordpage.staffPassword")} icon="lock">
        <p className="management-hint">{t("staffpasswordpage.changingItEndsAllExistingLoginsSignInAgain")}</p>
        <form className="entry-form" onSubmit={event => { event.preventDefault(); void form.submit() }}>
          <fieldset disabled={form.pending} className="entry-form">
            {[['currentPassword', t("staffpasswordpage.currentPassword"), 'current-password'], ['newPassword', t("staffpasswordpage.newPassword"), 'new-password']].map(([name, label, autoComplete]) => (
              <TextField key={name} label={label} name={name} type="password" autoComplete={autoComplete} required
                value={form.values[name]} onChange={event => form.change(name, event.target.value)} error={form.error?.fields?.[name]} />
            ))}
            <p className="management-hint">{t("staffpasswordpage.theNewPasswordMustBeAtLeast8Characters")}</p>
            <div className="management-actions">
              <a className="action action-secondary" href={routes.account}>{t("dialogs.cancel")}</a>
              <Button type="submit" disabled={form.pending}>{form.pending ? t("staffpasswordpage.changing") : t("accountsummary.changePassword")}</Button>
            </div>
          </fieldset>
          <FormError error={form.error} />
          <FormError error={form.refreshError} />
          {form.refreshError && <a href={routes.login} className="text-accent underline">{t("staffpasswordpage.goToSignIn")}</a>}
        </form>
      </EntryCard>
    </section>
  )
}
