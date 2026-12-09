import { createStaff } from '../../api/staffApi.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useStaffAccountForm } from './useStaffAccountForm.js'

/** #31 조립 경계: account, 소유 stores({id,name}[]), 성공 후 목록을 갱신할 onChanged(created)를 전달한다. */
export function StaffCreateForm({ account, stores, storesError, onChanged }) {
  if (account?.role !== 'OWNER') return <StatusMessage error>점주만 점원 계정을 생성할 수 있습니다.</StatusMessage>
  if (storesError) return <FormError error={storesError} />
  if (!stores) return <StatusMessage>점포 목록을 불러오는 중입니다.</StatusMessage>
  if (!stores.length) return <StatusMessage>점포를 먼저 등록한 뒤 점원 계정을 생성해 주세요.</StatusMessage>
  return <CreateEditor key={stores.map(store => store.id).join(',')} stores={stores} onChanged={onChanged} />
}

function CreateEditor({ stores, onChanged }) {
  const form = useStaffAccountForm({ mode: 'create', storeIds: stores.map(store => store.id), submit: createStaff, onChanged,
    postprocessErrorMessage: '변경은 저장되었지만 목록을 새로 불러오지 못했습니다. 목록을 다시 확인해 주세요.',
  })
  const { values, error, pending } = form
  const input = name => ({ name, value: values[name], onChange: event => form.change(name, event.target.value), error: error?.fields?.[name] })
  return (
    <form className="panel" onSubmit={event => { event.preventDefault(); void form.submit() }}>
      <h2 className="text-xl font-bold">점원 계정 만들기</h2>
      <fieldset disabled={pending} className="grid gap-5">
        <div className="space-y-1">
          <label htmlFor="staff-create-store" className="block text-sm font-semibold">소속 점포</label>
          <select id="staff-create-store" name="storeId" required value={values.storeId}
            onChange={event => form.change('storeId', event.target.value)} aria-invalid={Boolean(error?.fields?.storeId)}
            aria-describedby={error?.fields?.storeId ? 'staff-create-store-error' : undefined}
            className="w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5">
            <option value="">점포를 선택해 주세요</option>
            {stores.map(store => <option key={store.id} value={store.id}>{store.name}</option>)}
          </select>
          {error?.fields?.storeId && <p id="staff-create-store-error" className="text-sm text-[#912f28]">{error.fields.storeId}</p>}
        </div>
        <TextField label="로그인 ID" {...input('loginId')} autoComplete="off" required maxLength={64} />
        <TextField label="이름" {...input('displayName')} autoComplete="off" required maxLength={100} />
        <TextField label="비밀번호" {...input('password')} type="password" autoComplete="new-password" required />
        <p className="text-sm text-[#496452]">비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.</p>
        <fieldset className="grid gap-3">
          <legend className="mb-2 text-sm font-semibold">초기 권한</legend>
          {[['canViewDashboard', '대시보드 조회'], ['canCorrectReceipt', '실입고 정정']].map(([name, label]) => (
            <div key={name}>
              <label className="flex items-center gap-2"><input type="checkbox" name={name} checked={values[name]}
                onChange={event => form.change(name, event.target.checked)} />{label}</label>
              {error?.fields?.[name] && <p className="text-sm text-[#912f28]">{error.fields[name]}</p>}
            </div>
          ))}
        </fieldset>
        <Button type="submit" disabled={pending}>{pending ? '생성 중…' : '계정 만들기'}</Button>
      </fieldset>
      <FormError error={error} />
      {form.success && <StatusMessage>점원 계정을 생성했습니다.</StatusMessage>}
      <FormError error={form.refreshError} />
    </form>
  )
}
