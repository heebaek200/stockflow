import { t } from '../../i18n/index.js'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { createStaff } from '../../api/staffApi.js'
import { routes } from '../../app/routes.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useStaffAccountForm } from './useStaffAccountForm.js'

/** 점주가 소유한 점포에만 계정을 생성하고 저장 후 상위 목록을 갱신한다. */
export function StaffCreateForm({ account, stores, storesError, onChanged, disabled, onPendingChange }) {
  if (account?.role !== 'OWNER') return <StatusMessage error>{t("staffcreateform.onlyOwnersCanCreateStaffAccounts")}</StatusMessage>
  if (storesError) return <FormError error={storesError} />
  if (!stores) return <StatusMessage kind="loading">{t("staffcreateform.loadingStores")}</StatusMessage>
  if (!stores.length) return <StatusMessage>
    <span>{t("staffcreateform.registerAStoreBeforeCreatingAStaffAccount")}</span>
    {account.ownerContext?.entitlementState !== 'INACTIVE' && <a className="ml-2 underline" href={routes.newStore}>{t("staffcreateform.registerStore")}</a>}
  </StatusMessage>
  return <CreateEditor key={stores.map(store => store.id).join(',')} stores={stores} onChanged={onChanged} disabled={disabled} onPendingChange={onPendingChange} />
}

function CreateEditor({ stores, onChanged, disabled, onPendingChange }) {
  const form = useStaffAccountForm({ mode: 'create', storeIds: stores.map(store => store.id), submit: createStaff, onChanged,
    postprocessErrorMessage: t("staffaccountactions.changesSavedButTheListCouldNotBeReloaded"),
  })
  const { values, error, pending } = form
  const input = name => ({ name, value: values[name], onChange: event => form.change(name, event.target.value), error: error?.fields?.[name] })
  /** 생성과 목록 새로고침이 끝날 때까지 다른 계정 작업을 잠근다. */
  async function submit(event) {
    event.preventDefault()
    if (pending || disabled) return
    onPendingChange?.(true)
    try { await form.submit() } finally { onPendingChange?.(false) }
  }
  return <EntryCard heading={t("staffcreateform.createStaffAccount")} icon="user">
    <form className="entry-form" onSubmit={submit}>
      <fieldset disabled={pending || disabled} className="entry-form">
        <div className="space-y-1">
          <label htmlFor="staff-create-store" className="block text-sm font-semibold">{t("accountsummary.assignedStore")}</label>
          <select id="staff-create-store" name="storeId" required value={values.storeId}
            onChange={event => form.change('storeId', event.target.value)} aria-invalid={Boolean(error?.fields?.storeId)}
            aria-describedby={error?.fields?.storeId ? 'staff-create-store-error' : undefined}
            className="field">
            <option value="">{t("staffcreateform.selectAStore")}</option>
            {stores.map(store => <option key={store.id} value={store.id}>{store.name}</option>)}
          </select>
          {error?.fields?.storeId && <p id="staff-create-store-error" className="text-sm text-danger">{error.fields.storeId}</p>}
        </div>
        <p className="management-hint">{t("staffcreateform.theAssignedStoreCannotChangeAfterAccountCreationDelete")}</p>
        <TextField label={t("loginform.loginId")} {...input('loginId')} autoComplete="off" required maxLength={64} />
        <TextField label={t("purchaseforms.name")} {...input('displayName')} autoComplete="off" required maxLength={100} />
        <TextField label={t("loginform.password")} {...input('password')} type="password" autoComplete="new-password" required />
        <p className="management-hint">{t("usesignup.passwordMustBeAtLeast8CharactersAndAt")}</p>
        <fieldset>
          <legend className="mb-2 text-sm font-semibold">{t("staffcreateform.initialPermissions")}</legend>
          <div className="management-options">
            {[['canViewDashboard', t("staffcreateform.viewDashboard")], ['canCorrectReceipt', t("staffcreateform.correctGoodsReceipts")]].map(([name, label]) => (
              <div key={name}>
                <label className="flex items-center gap-2"><input type="checkbox" name={name} checked={values[name]}
                  onChange={event => form.change(name, event.target.checked)} />{label}</label>
                {error?.fields?.[name] && <p className="text-sm text-danger">{error.fields[name]}</p>}
              </div>
            ))}
          </div>
        </fieldset>
        <Button type="submit" disabled={pending}>{pending ? t("staffcreateform.creating") : t("staffcreateform.createAccount")}</Button>
      </fieldset>
      <FormError error={error} />
      {form.success && <StatusMessage kind="success">{t("staffcreateform.staffAccountCreated")}</StatusMessage>}
      <FormError error={form.refreshError} />
    </form>
  </EntryCard>
}
