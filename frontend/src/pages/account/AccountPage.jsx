import { useState } from 'react'
import { changeOwnerDisplayName, confirmOwnerDisplayName } from '../../api/accountApi.js'
import { getSessionSnapshot, signOut } from '../../auth/session.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { AccountSummary } from './AccountSummary.jsx'
import { OwnerWithdrawalForm } from './OwnerWithdrawalForm.jsx'

/** 인증이 필요한 계정 조회의 로딩·실패·성공 상태를 화면에 표시한다. */
export function AccountPage({ account }) {
  const logout = useRequestState()

  function endSession() {
    return logout.run(async () => {
      await signOut()
    })
  }

  return (
    <section className="management-page">
      <h1 className="page-title">내 계정</h1>
      <FormError error={logout.error} />
      {account && <AccountSummary account={account} pending={logout.pending} onLogout={endSession} />}
      {account?.role === 'OWNER' && <DisplayNameForm displayName={account.displayName} />}
      {account?.role === 'OWNER' && account.ownerContext?.canChangePassword && <OwnerWithdrawalForm />}
    </section>
  )
}

function DisplayNameForm({ displayName }) {
  const [draft, setDraft] = useState()
  const [outcome, setOutcome] = useState()
  const save = useRequestState()
  const name = draft ?? displayName

  function saved() {
    setDraft(undefined)
    setOutcome({ status: 'saved' })
  }

  async function confirm(attempt) {
    setOutcome({ ...attempt, status: 'checking' })
    try {
      const latestName = await confirmOwnerDisplayName(attempt.generation)
      if (latestName === attempt.name) saved()
      else setOutcome({ status: 'different' })
    } catch (error) {
      if (error.code === 'SESSION_CHANGED' || error.code === 'REQUEST_ABORTED') throw error
      setOutcome({ ...attempt, status: 'unknown', traceId: error.traceId })
    }
  }

  function submit(event) {
    event.preventDefault()
    if (outcome?.status === 'unknown') return
    const attempt = { name: name.trim(), generation: getSessionSnapshot().generation }
    void save.run(async () => {
      setOutcome(undefined)
      try {
        await changeOwnerDisplayName(attempt.name)
        saved()
      } catch (error) {
        if (error.code !== 'DISPLAY_NAME_SAVE_UNCONFIRMED') throw error
        await confirm(attempt)
      }
    })
  }

  return <EntryCard heading="닉네임 변경" icon="user">
    <form className="entry-form" onSubmit={submit}>
      <TextField label="닉네임" name="displayName" autoComplete="nickname" required
        value={name} disabled={save.pending} error={save.error?.fields?.displayName}
        onChange={event => { setDraft(event.target.value); setOutcome(undefined); save.clearError() }} />
      <div className="management-actions">
        <Button type="submit" disabled={save.pending || outcome?.status === 'unknown' || !name.trim() || name.trim() === displayName}>
          {save.pending && outcome?.status !== 'checking' ? '저장 중…' : '닉네임 저장'}
        </Button>
        {outcome?.status === 'unknown' && <Button secondary onClick={() => void save.run(() => confirm(outcome))}>다시 확인</Button>}
      </div>
      {outcome?.status === 'checking' && <StatusMessage kind="loading">닉네임 저장 여부를 확인하는 중입니다.</StatusMessage>}
      {outcome?.status === 'saved' && <StatusMessage kind="success">닉네임을 저장했습니다.</StatusMessage>}
      {outcome?.status === 'different' && <StatusMessage warning>새 닉네임이 아직 확인되지 않았습니다.</StatusMessage>}
      {outcome?.status === 'unknown' && <StatusMessage error traceId={outcome.traceId}>닉네임 저장 여부를 확인하지 못했습니다.</StatusMessage>}
      <FormError error={save.error} />
    </form>
  </EntryCard>
}
