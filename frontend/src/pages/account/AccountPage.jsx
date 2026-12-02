import { useEffect, useState } from 'react'
import { getCurrentAccount } from '../../api/accountApi.js'
import { routes } from '../../app/routes.js'
import { signOut } from '../../auth/session.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { AccountSummary } from './AccountSummary.jsx'

/** 인증이 필요한 계정 조회의 로딩·실패·성공 상태를 화면에 표시한다. */
export function AccountPage() {
  const [account, setAccount] = useState()
  const [loadError, setLoadError] = useState()
  const logout = useRequestState()

  useEffect(() => {
    let active = true
    getCurrentAccount().then(result => {
      if (active) setAccount(result)
    }).catch(failure => {
      if (!active) return
      if (failure.code === 'UNAUTHENTICATED') location.replace(routes.login)
      else setLoadError(failure)
    })
    return () => { active = false }
  }, [])

  function endSession() {
    return logout.run(async () => {
      await signOut()
      location.replace(routes.login)
    })
  }

  return (
    <section className="space-y-5">
      <h1 className="page-title">내 계정</h1>
      <FormError error={loadError ?? logout.error} />
      {!account && !loadError && <StatusMessage>계정 정보를 불러오는 중입니다.</StatusMessage>}
      {account && <AccountSummary account={account} pending={logout.pending} onLogout={endSession} />}
    </section>
  )
}
