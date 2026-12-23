import { EntryCard } from '../inventory/EntryLayout.jsx'
import { useState } from 'react'
import { clearLoginError, getSessionSnapshot, lastLoginRole, signIn } from '../../auth/session.js'
import { useRequestState } from '../../hooks/useRequestState.js'
import { AccountTypeTabs } from './AccountTypeTabs.jsx'
import { LoginForm } from './LoginForm.jsx'
import { SocialButtons } from '../../components/forms/SocialButtons.jsx'
import { routes } from '../../app/routes.js'

/** 로그인 역할을 관리하고 계정별 인증 입력과 소셜 인증 진입을 구분한다. */
export function LoginPage({ loginDraft, loginError }) {
  const [role, setRole] = useState(() => {
    const notice = getSessionSnapshot().notice

    if (['cancelled', 'failed'].includes(notice?.kind)) {
      return 'owner'
    }

    return loginDraft?.current?.role || lastLoginRole()
  })
  const { pending, error, run, clearError } = useRequestState()

  function changeRole(nextRole) {
    if (loginDraft) loginDraft.current = { role: nextRole }
    setRole(nextRole)
    clearError()
    clearLoginError()
  }

  function login(credentials) {
    clearLoginError()
    if (loginDraft) loginDraft.current = { role, credentials }
    return run(async () => {
      await signIn(role, credentials)
      if (loginDraft) loginDraft.current = undefined
    })
  }

  return (
    <section className="management-page auth-entry">
      <h1 className="page-title">로그인</h1>
      <EntryCard heading={role === 'owner' ? '점주 로그인' : '점원 로그인'} icon="lock">
        <AccountTypeTabs role={role} pending={pending} onChange={changeRole} />
        <LoginForm key={role} role={role} pending={pending} error={error || loginError} onLogin={login}
          credentials={loginDraft?.current?.role === role ? loginDraft.current.credentials : undefined} />
        {role === 'owner' && <>
          <a href={routes.signup} className="action action-secondary">직접 가입</a>
          <SocialButtons disabled={pending} />
        </>}
      </EntryCard>
    </section>
  )
}
