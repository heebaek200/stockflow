import { useState } from 'react'
import { withdrawOwner } from '../../auth/session.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { EntryCard } from '../inventory/EntryLayout.jsx'

/** 현재 비밀번호로 탈퇴를 요청하고 점포가 남으면 별도로 확인한다. */
export function OwnerWithdrawalForm() {
  const [open, setOpen] = useState(false)
  const [password, setPassword] = useState('')
  const [confirmStores, setConfirmStores] = useState(false)
  const withdrawal = useRequestState()

  function cancel() {
    setOpen(false)
    setPassword('')
    setConfirmStores(false)
    withdrawal.clearError()
  }

  function submit(event) {
    event.preventDefault()
    void withdrawal.run(async () => {
      try {
        await withdrawOwner({ currentPassword: password, confirmStores })
      } catch (error) {
        if (error.code !== 'OWNER_WITHDRAWAL_STORE_CONFIRMATION') throw error
        setConfirmStores(true)
      }
    })
  }

  return <EntryCard heading="회원 탈퇴" icon="lock">
    {!open ? <Button danger onClick={() => setOpen(true)}>회원 탈퇴</Button> :
      <form className="entry-form" onSubmit={submit}>
        {confirmStores && <StatusMessage warning>
          운영 중인 점포가 남아 있습니다. 탈퇴하면 소속 점원도 점포에 접근할 수 없습니다. 그래도 계정을 삭제하시겠습니까?
        </StatusMessage>}
        <TextField label="현재 비밀번호" name="withdrawalPassword" type="password" autoComplete="current-password"
          required maxLength={72} value={password} disabled={withdrawal.pending}
          error={withdrawal.error?.fields?.currentPassword}
          onChange={event => { setPassword(event.target.value); withdrawal.clearError() }} />
        <FormError error={withdrawal.error} />
        <div className="management-actions">
          <Button secondary disabled={withdrawal.pending} onClick={cancel}>취소</Button>
          <Button danger type="submit" disabled={withdrawal.pending || !password}>
            {withdrawal.pending ? '처리 중…' : confirmStores ? '네, 계정 삭제' : '탈퇴 요청'}
          </Button>
        </div>
      </form>}
  </EntryCard>
}
