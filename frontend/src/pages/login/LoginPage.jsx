import { useState } from 'react'
import { clearLoginError, signIn } from '../../auth/session.js'
import { useRequestState } from '../../hooks/useRequestState.js'
import { AccountTypeTabs } from './AccountTypeTabs.jsx'
import { LoginForm } from './LoginForm.jsx'
import { SocialButtons } from '../../components/forms/SocialButtons.jsx'

/** 로그인 역할을 관리하고 인증에 성공하면 내 계정 화면으로 이동한다. */
export function LoginPage({ loginDraft, loginError }) {
  const [role, setRole] = useState(loginDraft?.current?.role || 'owner')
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
    <section className="space-y-6">
      <h1 className="page-title">로그인</h1>
      <AccountTypeTabs role={role} pending={pending} onChange={changeRole} />
      <LoginForm key={role} role={role} pending={pending} error={error || loginError} onLogin={login}
        credentials={loginDraft?.current?.role === role ? loginDraft.current.credentials : undefined} />
      {role === 'owner' && <SocialButtons disabled={pending} />}
    </section>
  )
}
