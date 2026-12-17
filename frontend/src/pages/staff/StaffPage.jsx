import { useCallback, useEffect, useRef, useState } from 'react'
import { listStores } from '../../api/storeApi.js'
import { listStaff, updateStaffPermissions, revokeStaffAssignment, restoreStaffAssignment } from '../../api/staffApi.js'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StaffCreateForm } from './StaffCreateForm.jsx'
import { StaffAccountActions } from './StaffAccountActions.jsx'
import { changeAssignment, fetchAllPages } from './staffManagement.js'

/** 점원의 고정 소속 점포와 배정·권한을 관리하고 기존 계정 폼을 조립한다. */
export function StaffPage({ account }) {
  if (account?.role !== 'OWNER') return <StatusMessage error>점주만 점원을 관리할 수 있습니다.</StatusMessage>
  return <StaffManagement key={account.accountId} account={account} />
}

function StaffManagement({ account }) {
  const [stores, setStores] = useState()
  const [storesError, setStoresError] = useState()
  const [storeReload, setStoreReload] = useState(0)
  const [storeId, setStoreId] = useState('')
  const [items, setItems] = useState([])
  const [pending, setPending] = useState(true)
  const [error, setError] = useState()
  const [revision, setRevision] = useState(0)
  const [selectedId, setSelectedId] = useState()
  const [saving, setSaving] = useState(false)
  const [accountPending, setAccountPending] = useState(false)
  const [result, setResult] = useState()
  const sequence = useRef(0)
  const refreshController = useRef()
  const mutation = useRef(false)
  const currentStoreId = useRef(storeId)
  currentStoreId.current = storeId
  const selected = items.find(staff => staff.id === selectedId)

  useEffect(() => {
    let active = true
    const controller = new AbortController()
    setStoresError(undefined)
    void fetchAllPages(listStores, {}, controller.signal).then(value => { if (active) setStores(value) }, failure => { if (active) setStoresError(failure) })
    return () => { active = false; controller.abort() }
  }, [storeReload])

  const refresh = useCallback(async () => {
    const current = ++sequence.current
    const controller = new AbortController()
    refreshController.current?.abort()
    refreshController.current = controller
    setPending(true); setError(undefined)
    try {
      const value = await fetchAllPages(listStaff, { storeId: currentStoreId.current }, controller.signal)
      if (sequence.current === current) {
        setItems(value); setRevision(previous => previous + 1)
        setResult(previous => previous?.refreshError ? { ...previous, refreshError: undefined } : previous)
      }
    } catch (failure) {
      if (sequence.current === current) setError(failure)
      throw failure
    } finally {
      if (refreshController.current === controller) refreshController.current = undefined
      if (sequence.current === current) setPending(false)
    }
  }, [])
  useEffect(() => {
    setSelectedId(undefined)
    void refresh().catch(() => {})
    return () => {
      sequence.current++
      refreshController.current?.abort()
    }
  }, [refresh, storeId])

  async function accountChanged(change) {
    setResult(undefined)
    try {
      await refresh()
      if (change?.type === 'delete') setResult({ message: '점원 계정을 삭제했습니다.' })
    } catch {
      setResult({ message: change?.type === 'delete' ? '점원 계정을 삭제했습니다.' : undefined,
        refreshError: new Error('변경은 저장되었지만 목록을 새로 불러오지 못했습니다. 목록을 다시 확인해 주세요.') })
    }
  }

  async function apply(save) {
    if (mutation.current) return
    mutation.current = true; setSaving(true); setResult(undefined)
    try {
      const outcome = await changeAssignment(save, refresh)
      setResult({ ...outcome, message: outcome.saved ? '배정·권한 변경을 저장했습니다.' : undefined })
    } finally { mutation.current = false; setSaving(false) }
  }

  const blocked = pending || Boolean(error) || saving || accountPending
  return <section className="space-y-6">
    <div><h1 className="page-title">점원 관리</h1>
      <p className="mt-2 text-sm text-[#496452]">점원 계정과 점포 배정, 개별 권한을 관리합니다. 점포 이동은 기존 계정을 삭제한 뒤 새 점포에서 계정을 생성해 주세요.</p></div>
    {account.entitlementActive === false && <StatusMessage error>유효한 이용권이 없습니다. 목록은 조회할 수 있으며 변경하려면 이용권이 필요합니다.</StatusMessage>}
    <div inert={accountPending ? true : undefined}><StaffCreateForm account={account} stores={stores} storesError={storesError} onChanged={accountChanged} /></div>
    {storesError && <Button secondary onClick={() => setStoreReload(value => value + 1)}>점포 목록 다시 불러오기</Button>}
    <section className="panel space-y-5" aria-label="점원 목록">
      <div className="flex flex-wrap items-end justify-between gap-3"><h2 className="text-xl font-bold">점원 목록</h2>
        <div><label htmlFor="staff-filter" className="block text-sm font-semibold">소유 점포 필터</label>
          <select id="staff-filter" className="mt-1 max-w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2"
            value={storeId} disabled={!stores || saving || accountPending || Boolean(storesError)} onChange={event => setStoreId(event.target.value)}>
            <option value="">전체 점포</option>{stores?.map(store => <option key={store.id} value={store.id}>{store.name}</option>)}
          </select></div></div>
      {result?.message && <StatusMessage>{result.message}</StatusMessage>}
      <FormError error={result?.error} /><FormError error={result?.refreshError} />
      {pending && <StatusMessage>점원 목록을 불러오는 중입니다.</StatusMessage>}
      <FormError error={error} />
      <Button secondary disabled={pending || saving || accountPending} onClick={() => { void refresh().catch(() => {}) }}>목록 다시 불러오기</Button>
      {!pending && !error && !items.length && <StatusMessage>선택한 조건에 해당하는 점원이 없습니다.</StatusMessage>}
      <div aria-busy={pending} hidden={pending || Boolean(error)} className="grid gap-4">
        {items.map(staff => <article key={`${staff.id}:${revision}`} className="min-w-0 rounded-xl border border-[#dce4dc] p-4">
          <div className="mb-4 flex flex-wrap items-start justify-between gap-3">
            <div className="min-w-0 break-words"><h3 className="font-bold">{staff.displayName}</h3><p className="text-sm">{staff.loginId}</p>
              <p className="text-sm">소속 점포: {stores?.find(store => store.id === staff.storeId)?.name ?? `점포 ${staff.storeId}`}</p></div>
            <span className="rounded-lg bg-[#edf3ed] px-3 py-1 text-sm">{staff.assignmentActive ? '활성 배정' : '배정 회수됨'}</span>
          </div>
          <AssignmentEditor staff={staff} disabled={blocked} onSave={apply} />
          <Button secondary disabled={blocked} onClick={() => setSelectedId(staff.id)}>계정 관리: {staff.displayName}</Button>
        </article>)}
      </div>
    </section>
    {selected && <div hidden={pending || Boolean(error)} inert={pending || Boolean(error) || saving ? true : undefined}>
      <StaffAccountActions account={account} staff={selected} onChanged={accountChanged} onPendingChange={setAccountPending} />
    </div>}
  </section>
}

function AssignmentEditor({ staff, disabled, onSave }) {
  const [dashboard, setDashboard] = useState(staff.assignmentActive && staff.canViewDashboard)
  const [receipt, setReceipt] = useState(staff.assignmentActive && staff.canCorrectReceipt)
  const [restore, setRestore] = useState(false)
  const [revoke, setRevoke] = useState(false)
  const body = { canViewDashboard: dashboard, canCorrectReceipt: receipt }
  return <fieldset disabled={disabled} className="mb-4 grid gap-3">
    <legend className="mb-2 font-semibold">{restore ? '복원할 권한 선택' : '개별 권한'}</legend>
    <label className="flex items-center gap-2"><input type="checkbox" checked={dashboard}
      disabled={!staff.assignmentActive && !restore} onChange={event => setDashboard(event.target.checked)} />대시보드 조회</label>
    <label className="flex items-center gap-2"><input type="checkbox" checked={receipt}
      disabled={!staff.assignmentActive && !restore} onChange={event => setReceipt(event.target.checked)} />실입고 정정</label>
    {staff.assignmentActive ? <>
      <Button disabled={disabled || (dashboard === staff.canViewDashboard && receipt === staff.canCorrectReceipt)}
        onClick={() => { void onSave(() => updateStaffPermissions(staff.id, body)) }}>권한 저장</Button>
      {!revoke ? <Button secondary onClick={() => setRevoke(true)}>배정 회수</Button> : <>
        <p>배정을 회수하면 다음 요청부터 점포 접근이 차단되고 두 권한이 모두 해제됩니다. 회수할까요?</p>
        <div className="flex flex-wrap gap-3"><Button onClick={() => { void onSave(() => revokeStaffAssignment(staff.id)) }}>회수 확인</Button>
          <Button secondary onClick={() => setRevoke(false)}>취소</Button></div>
      </>}
    </> : restore ? <>
      <p>원래 소속 점포(점포 {staff.storeId})로 복원합니다. 다른 점포로 변경할 수 없습니다.</p>
      <div className="flex flex-wrap gap-3"><Button onClick={() => { void onSave(() => restoreStaffAssignment(staff.id, body)) }}>복원 확인</Button>
        <Button secondary onClick={() => { setRestore(false); setDashboard(false); setReceipt(false) }}>취소</Button></div>
    </> : <Button secondary onClick={() => setRestore(true)}>원래 점포로 복원</Button>}
  </fieldset>
}
