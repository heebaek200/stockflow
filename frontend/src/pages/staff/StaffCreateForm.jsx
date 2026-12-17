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
  if (account?.role !== 'OWNER') return <StatusMessage error>점주만 점원 계정을 생성할 수 있습니다.</StatusMessage>
  if (storesError) return <FormError error={storesError} />
  if (!stores) return <StatusMessage kind="loading">점포 목록을 불러오는 중입니다.</StatusMessage>
  if (!stores.length) return <StatusMessage>
    <span>점포를 먼저 등록한 뒤 점원 계정을 생성해 주세요.</span>
    {account.ownerContext?.entitlementState !== 'INACTIVE' && <a className="ml-2 underline" href={routes.newStore}>점포 등록</a>}
  </StatusMessage>
  return <CreateEditor key={stores.map(store => store.id).join(',')} stores={stores} onChanged={onChanged} disabled={disabled} onPendingChange={onPendingChange} />
}

function CreateEditor({ stores, onChanged, disabled, onPendingChange }) {
  const form = useStaffAccountForm({ mode: 'create', storeIds: stores.map(store => store.id), submit: createStaff, onChanged,
    postprocessErrorMessage: '변경은 저장되었지만 목록을 새로 불러오지 못했습니다. 목록을 다시 확인해 주세요.',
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
  return <EntryCard heading="점원 계정 만들기" icon="user">
    <form className="entry-form" onSubmit={submit}>
      <fieldset disabled={pending || disabled} className="entry-form">
        <div className="space-y-1">
          <label htmlFor="staff-create-store" className="block text-sm font-semibold">소속 점포</label>
          <select id="staff-create-store" name="storeId" required value={values.storeId}
            onChange={event => form.change('storeId', event.target.value)} aria-invalid={Boolean(error?.fields?.storeId)}
            aria-describedby={error?.fields?.storeId ? 'staff-create-store-error' : undefined}
            className="field">
            <option value="">점포를 선택해 주세요</option>
            {stores.map(store => <option key={store.id} value={store.id}>{store.name}</option>)}
          </select>
          {error?.fields?.storeId && <p id="staff-create-store-error" className="text-sm text-danger">{error.fields.storeId}</p>}
        </div>
        <p className="management-hint">소속 점포는 계정 생성 후 변경할 수 없습니다. 점포를 옮기려면 기존 계정을 삭제하고 새 계정을 만들어 주세요.</p>
        <TextField label="로그인 ID" {...input('loginId')} autoComplete="off" required maxLength={64} />
        <TextField label="이름" {...input('displayName')} autoComplete="off" required maxLength={100} />
        <TextField label="비밀번호" {...input('password')} type="password" autoComplete="new-password" required />
        <p className="management-hint">비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.</p>
        <fieldset>
          <legend className="mb-2 text-sm font-semibold">초기 권한</legend>
          <div className="management-options">
            {[['canViewDashboard', '대시보드 조회'], ['canCorrectReceipt', '실입고 정정']].map(([name, label]) => (
              <div key={name}>
                <label className="flex items-center gap-2"><input type="checkbox" name={name} checked={values[name]}
                  onChange={event => form.change(name, event.target.checked)} />{label}</label>
                {error?.fields?.[name] && <p className="text-sm text-danger">{error.fields[name]}</p>}
              </div>
            ))}
          </div>
        </fieldset>
        <Button type="submit" disabled={pending}>{pending ? '생성 중…' : '계정 만들기'}</Button>
      </fieldset>
      <FormError error={error} />
      {form.success && <StatusMessage kind="success">점원 계정을 생성했습니다.</StatusMessage>}
      <FormError error={form.refreshError} />
    </form>
  </EntryCard>
}
