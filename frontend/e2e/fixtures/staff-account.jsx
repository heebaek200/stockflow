import React, { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { restoreSession, getSessionSnapshot, requestWithSession } from '../../src/auth/session.js'
import { request } from '../../src/api/http.js'
import { StaffCreateForm } from '../../src/pages/staff/StaffCreateForm.jsx'
import { StaffAccountActions } from '../../src/pages/staff/StaffAccountActions.jsx'
import '../../src/style.css'

/** #31의 제품 화면을 만들지 않고 부모의 점포 전달·목록 갱신 콜백만 시험한다. */
function Fixture() {
  const [account, setAccount] = useState(), [stores, setStores] = useState(), [members, setMembers] = useState([])
  const [updates, setUpdates] = useState(0), [error, setError] = useState()
  async function load() {
    const result = await requestWithSession(accessToken => request('/api/staff', { accessToken }))
    setMembers(result.items)
    setUpdates(value => value + 1)
  }
  useEffect(() => {
    void (async () => {
      await restoreSession()
      setAccount(getSessionSnapshot().account)
      const owned = await requestWithSession(accessToken => request('/api/stores?size=100', { accessToken }))
      setStores(owned.items)
      await load()
    })().catch(setError)
  }, [])
  return <main className="mx-auto max-w-lg space-y-5 px-5 py-10">
    {error && <p role="alert">{error.message}</p>}
    <output aria-label="목록 갱신 횟수">{updates}</output>
    <output aria-label="점원 수">{members.length}</output>
    {account && <StaffCreateForm account={account} stores={stores} onChanged={load} />}
    {account && members[0] && <StaffAccountActions account={account} staff={members[0]} onChanged={load} />}
  </main>
}
createRoot(document.getElementById('root')).render(<Fixture />)
