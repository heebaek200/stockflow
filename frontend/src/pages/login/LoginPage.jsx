import { useState } from 'react'
import { signIn } from '../../auth/session.js'
import { useRequestState } from '../../hooks/useRequestState.js'
import { AccountTypeTabs } from './AccountTypeTabs.jsx'
import { LoginForm } from './LoginForm.jsx'
import { SocialButtons } from '../../components/forms/SocialButtons.jsx'

/** 로그인 역할을 관리하고 인증에 성공하면 내 계정 화면으로 이동한다. */
export function LoginPage() {
  const [role, setRole] = useState('owner')
  const { pending, error, run, clearError } = useRequestState()

  function changeRole(nextRole) {
    setRole(nextRole)
    clearError()
  }

  function login(credentials) {
    return run(async () => {
      await signIn(role, credentials)
    })
  }

  return (
    <section className="space-y-6">
      <h1 className="page-title">로그인</h1>
      <AccountTypeTabs role={role} pending={pending} onChange={changeRole} />
      <LoginForm key={role} role={role} pending={pending} error={error} onLogin={login} />
      {role === 'owner' && <SocialButtons disabled={pending} />}
    </section>
  )
}
