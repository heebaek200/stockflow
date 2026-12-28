import { t } from '../../i18n/index.js'
import { useState } from 'react'
import { deleteStaff, resetStaffPassword } from '../../api/staffApi.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useStaffAccountForm } from './useStaffAccountForm.js'

/** 계정 관리 창에서는 상위 제목을 사용하고, 대상이 바뀌면 이전 비밀번호와 삭제 확인을 폐기한다. */
export function StaffAccountActions({ account, staff, onChanged, onPendingChange, embedded = false }) {
  if (account?.role !== 'OWNER') return <StatusMessage error>{t("staffaccountactions.onlyOwnersCanManageStaffAccounts")}</StatusMessage>
  if (!staff) return null
  return <Actions key={staff.id} embedded={embedded} staff={staff} onChanged={onChanged} onPendingChange={onPendingChange} />
}

function Actions({ staff, onChanged, onPendingChange, embedded }) {
  const [confirmDelete, setConfirmDelete] = useState(false)
  const reset = useStaffAccountForm({ mode: 'reset', submit: body => resetStaffPassword(staff.id, body),
    postprocessErrorMessage: t("staffaccountactions.changesSavedButTheListCouldNotBeReloaded"),
    onChanged: () => onChanged?.({ type: 'reset', staffId: staff.id }) })
  const removal = useStaffAccountForm({ mode: 'delete', submit: () => deleteStaff(staff.id),
    postprocessErrorMessage: t("staffaccountactions.changesSavedButTheListCouldNotBeReloaded"),
    onChanged: () => onChanged?.({ type: 'delete', staffId: staff.id }) })
  const pending = reset.pending || removal.pending
  async function submit(action) {
    if (pending) return
    onPendingChange?.(true)
    try { await action.submit() } finally { onPendingChange?.(false) }
  }
  if (removal.success) return <><StatusMessage kind="success">{t("staffaccountactions.staffAccountDeleted")}</StatusMessage><FormError error={removal.refreshError} /></>
  return (
    <section className={embedded ? 'grid min-w-0 gap-4' : 'panel'} aria-label={t("staffaccountactions.manageAccount", { v0: staff.displayName })}>
      {embedded ? <div className="rounded-control bg-canvas p-3">
        <strong>{staff.displayName}</strong>
        <p className="management-hint">{t("staffaccountactions.loginId") + " "}{staff.loginId}</p>
      </div> : <h2 className="text-xl font-bold">{staff.displayName}{" " + t("staffaccountactions.manageAccountContext774")}</h2>}
      <form className="entry-form" onSubmit={event => { event.preventDefault(); if (!confirmDelete) void submit(reset) }}>
        <fieldset disabled={pending || confirmDelete} className="entry-form">
          <TextField label={t("staffpasswordpage.newPassword")} name="newPassword" type="password" autoComplete="new-password" required
            value={reset.values.newPassword} onChange={event => reset.change('newPassword', event.target.value)} error={reset.error?.fields?.newPassword} />
          <p className="text-sm text-muted">{t("staffaccountactions.atLeast8CharactersAndAtMost72Utf")}</p>
          <Button type="submit" disabled={pending}>{reset.pending ? t("staffaccountactions.resetting") : t("staffaccountactions.resetPassword")}</Button>
        </fieldset>
        <FormError error={reset.error} />
        {reset.success && <StatusMessage kind="success">{t("staffaccountactions.passwordReset")}</StatusMessage>}
        <FormError error={reset.refreshError} />
      </form>
      {!confirmDelete ? <Button danger disabled={pending} onClick={() => setConfirmDelete(true)}>{t("staffaccountactions.deleteAccount")}</Button> : (
        <div className="grid gap-3 border-t border-line pt-4">
          <p>{staff.displayName}{" " + t("staffaccountactions.deleteThisAccountLoginAndStoreAccessWillBe")}</p>
          <div className="flex gap-3">
            <Button danger disabled={pending} onClick={() => { void submit(removal) }}>{removal.pending ? t("staffaccountactions.deleting") : t("ownerboardpage.delete")}</Button>
            <Button secondary disabled={pending} onClick={() => setConfirmDelete(false)}>{t("dialogs.cancel")}</Button>
          </div>
          <FormError error={removal.error} />
        </div>
      )}
    </section>
  )
}
