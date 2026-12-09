import { useState } from 'react'
import { deleteStaff, resetStaffPassword } from '../../api/staffApi.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useStaffAccountForm } from './useStaffAccountForm.js'

/** #31 조립 경계: 목록의 대상 staff({id,displayName})와 onChanged({type,staffId})를 전달한다. */
export function StaffAccountActions({ account, staff, onChanged, onPendingChange }) {
  if (account?.role !== 'OWNER') return <StatusMessage error>점주만 점원 계정을 관리할 수 있습니다.</StatusMessage>
  if (!staff) return null
  return <Actions key={staff.id} staff={staff} onChanged={onChanged} onPendingChange={onPendingChange} />
}

function Actions({ staff, onChanged, onPendingChange }) {
  const [confirmDelete, setConfirmDelete] = useState(false)
  const reset = useStaffAccountForm({ mode: 'reset', submit: body => resetStaffPassword(staff.id, body),
    postprocessErrorMessage: '변경은 저장되었지만 목록을 새로 불러오지 못했습니다. 목록을 다시 확인해 주세요.',
    onChanged: () => onChanged?.({ type: 'reset', staffId: staff.id }) })
  const removal = useStaffAccountForm({ mode: 'delete', submit: () => deleteStaff(staff.id),
    postprocessErrorMessage: '변경은 저장되었지만 목록을 새로 불러오지 못했습니다. 목록을 다시 확인해 주세요.',
    onChanged: () => onChanged?.({ type: 'delete', staffId: staff.id }) })
  const pending = reset.pending || removal.pending
  async function submit(action) {
    if (pending) return
    onPendingChange?.(true)
    try { await action.submit() } finally { onPendingChange?.(false) }
  }
  if (removal.success) return <><StatusMessage>점원 계정을 삭제했습니다.</StatusMessage><FormError error={removal.refreshError} /></>
  return (
    <section className="panel" aria-label={`${staff.displayName} 계정 관리`}>
      <h2 className="text-xl font-bold">{staff.displayName} 계정 관리</h2>
      <form className="grid gap-4" onSubmit={event => { event.preventDefault(); void submit(reset) }}>
        <fieldset disabled={pending} className="grid gap-4">
          <TextField label="새 비밀번호" name="newPassword" type="password" autoComplete="new-password" required
            value={reset.values.newPassword} onChange={event => reset.change('newPassword', event.target.value)} error={reset.error?.fields?.newPassword} />
          <p className="text-sm text-[#496452]">8자 이상, UTF-8로 72바이트 이하. 재설정하면 점원의 기존 로그인이 종료됩니다.</p>
          <Button type="submit" disabled={pending}>{reset.pending ? '재설정 중…' : '비밀번호 재설정'}</Button>
        </fieldset>
        <FormError error={reset.error} />
        {reset.success && <StatusMessage>비밀번호를 재설정했습니다.</StatusMessage>}
        <FormError error={reset.refreshError} />
      </form>
      {!confirmDelete ? <Button secondary disabled={pending} onClick={() => setConfirmDelete(true)}>계정 삭제</Button> : (
        <div className="grid gap-3 border-t border-[#dce4dc] pt-4">
          <p>{staff.displayName} 계정을 삭제할까요? 로그인과 점포 접근이 차단되며 기존 작업 이력은 보존됩니다.</p>
          <div className="flex gap-3">
            <Button disabled={pending} onClick={() => { void submit(removal) }}>{removal.pending ? '삭제 중…' : '삭제'}</Button>
            <Button secondary disabled={pending} onClick={() => setConfirmDelete(false)}>취소</Button>
          </div>
          <FormError error={removal.error} />
        </div>
      )}
    </section>
  )
}
