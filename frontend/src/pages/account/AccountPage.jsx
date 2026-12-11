import { signOut } from '../../auth/session.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { AccountSummary } from './AccountSummary.jsx'

/** 인증이 필요한 계정 조회의 로딩·실패·성공 상태를 화면에 표시한다. */
export function AccountPage({ account }) {
  const logout = useRequestState()

  function endSession() {
    return logout.run(async () => {
      await signOut()
    })
  }

  return (
    <section className="space-y-5">
      <h1 className="page-title">내 계정</h1>
      <FormError error={logout.error} />
      {account && <AccountSummary account={account} pending={logout.pending} onLogout={endSession} />}
      {account?.role === 'STAFF' && account.entitlementActive && account.staffContext?.storeId && (
        <a className="text-sm font-semibold text-[#204d35] underline"
          href={`/stores/${encodeURIComponent(account.staffContext.storeId)}/items`}>품목·재고 조회</a>
      )}
    </section>
  )
}
