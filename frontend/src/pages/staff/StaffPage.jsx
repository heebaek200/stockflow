import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { listStores } from '../../api/storeApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { listStaff, updateStaffPermissions, revokeStaffAssignment, restoreStaffAssignment } from '../../api/staffApi.js'
import { Button } from '../../components/ui/Button.jsx'
import { StatusBadge, StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StaffCreateForm } from './StaffCreateForm.jsx'
import { StaffAccountActions } from './StaffAccountActions.jsx'
import { changeAssignment } from './staffManagement.js'
import { EntitlementNotice } from '../AccessErrorPage.jsx'
import { fetchAllPages } from '../../utils/pagination.js'

/** 점원의 고정 소속 점포와 배정·권한을 관리하고 기존 계정 폼을 조립한다. */
export function StaffPage({ account, managementStoreNotice }) {
  if (account?.role !== 'OWNER') return <StatusMessage error>점주만 점원을 관리할 수 있습니다.</StatusMessage>
  return <StaffManagement key={account.accountId} account={account} managementStoreNotice={managementStoreNotice} />
}

function StaffManagement({ account, managementStoreNotice }) {
  const [stores, setStores] = useState()
  const [storesError, setStoresError] = useState()
  const [storeReload, setStoreReload] = useState(0)
  const [storeId, setStoreId] = useState('')
  const staffRequest = useMemo(() => createLatestRequest(
    signal => fetchAllPages(listStaff, { storeId }, signal),
    { initialStatus: 'loading', isEmpty: value => value.length === 0, keepPreviousDataOnRefresh: true },
  ), [storeId])
  const staffState = useSyncExternalStore(staffRequest.subscribe, staffRequest.getSnapshot, staffRequest.getSnapshot)
  const items = staffState.data ?? []
  const pending = staffState.pending
  const refreshing = staffState.refreshing
  const error = staffState.error
  const [revision, setRevision] = useState(0)
  const [selectedId, setSelectedId] = useState()
  const [saving, setSaving] = useState(false)
  const [accountPending, setAccountPending] = useState(false)
  const [result, setResult] = useState()
  const mutation = useRef(false)
  const selected = items.find(staff => staff.id === selectedId)

  useEffect(() => {
    let active = true
    const controller = new AbortController()
    setStoresError(undefined)
    void fetchAllPages(listStores, {}, controller.signal).then(value => { if (active) setStores(value) }, failure => { if (active) setStoresError(failure) })
    return () => { active = false; controller.abort() }
  }, [storeReload])

  const refresh = useCallback(async () => {
    await staffRequest.load()
    const state = staffRequest.getSnapshot()
    if (state.status === 'error') throw state.error
    setRevision(previous => previous + 1)
    setResult(previous => previous?.refreshError ? { ...previous, refreshError: undefined } : previous)
  }, [staffRequest])
  useEffect(() => {
    setSelectedId(undefined)
    void refresh().catch(() => {})
    return staffRequest.cancel
  }, [refresh, storeId])

  /** 계정 저장과 목록 재조회 실패를 구분하고 삭제된 대상의 편집 창을 닫는다. */
  async function accountChanged(change) {
    setResult(undefined)
    if (change?.type === 'delete') setSelectedId(undefined)
    try {
      await refresh()
      if (change?.type === 'delete') setResult({ message: '점원 계정을 삭제했습니다.' })
    } catch {
      setResult({ message: change?.type === 'delete' ? '점원 계정을 삭제했습니다.' : undefined,
        refreshError: new Error('변경은 저장되었지만 목록을 새로 불러오지 못했습니다. 목록을 다시 확인해 주세요.') })
    }
  }

  /** 직전 배정 변경의 결과를 확인할 때까지 다른 변경을 차단한다. */
  async function apply(save) {
    if (mutation.current) return
    mutation.current = true; setSaving(true); setResult(undefined)
    try {
      const outcome = await changeAssignment(save, refresh)
      setResult({ ...outcome, message: outcome.saved ? '배정·권한 변경을 저장했습니다.' : undefined })
    } finally { mutation.current = false; setSaving(false) }
  }

  const canEdit = account.entitlementActive ?? (account.ownerContext?.entitlementState === 'ACTIVE')
  const showCreate = !storesError && (canEdit || stores?.length === 0)
  const showAccountDialog = canEdit && Boolean(selected)
  const blocked = pending || refreshing || Boolean(error) || saving || accountPending
  return <section className="management-page">
    <header className="management-title">
      <h1 className="page-title">점원 관리</h1>
      {showCreate && stores?.length > 0 && <a className="management-link staff-jump" href="#staff-create"><Icon name="plus" size={16} />점원 계정 만들기</a>}
    </header>
    {!showAccountDialog && managementStoreNotice}
    {!canEdit && <StatusMessage>유효한 이용권이 없습니다. 목록은 조회할 수 있으며 변경하려면 이용권이 필요합니다.</StatusMessage>}
    {!canEdit && account?.ownerContext?.entitlementState === 'INACTIVE'
      ? <EntitlementNotice account={account} />
      : !canEdit && <StatusMessage>유효한 이용권이 없습니다. 목록은 조회할 수 있으며 변경하려면 이용권이 필요합니다.</StatusMessage>}
    {storesError && <><FormError error={storesError} />
      <Button secondary onClick={() => setStoreReload(value => value + 1)}>점포 목록 다시 불러오기</Button></>}
    <div className={showCreate ? 'staff-columns' : undefined}>
      <EntryCard heading="점원 목록" icon="people" aria-label="점원 목록" id="staff-list"
        tools={!pending && !error && <span className="management-count">총 {items.length}명</span>}>
        <div className="staff-filter">
          <label htmlFor="staff-filter" className="grid min-w-0 gap-1 text-sm font-semibold">소유 점포 필터
            <select id="staff-filter" className="field" value={storeId}
              disabled={!stores || saving || accountPending || Boolean(storesError)}
              onChange={event => { setStoreId(event.target.value); setResult(undefined) }}>
              <option value="">전체 점포</option>
              {stores?.map(store => <option key={store.id} value={store.id}>{store.name}</option>)}
            </select>
          </label>
          <Button secondary aria-label="목록 다시 불러오기" disabled={pending || refreshing || saving || accountPending}
            onClick={() => { void refresh().catch(() => {}) }}><Icon name="refresh" size={16} />새로고침</Button>
        </div>
        {result?.message && <StatusMessage kind="success">{result.message}</StatusMessage>}
        <FormError error={result?.error} /><FormError error={result?.refreshError} />
        {pending && <StatusMessage kind="loading">점원 목록을 불러오는 중입니다.</StatusMessage>}
        <FormError error={error} />
        {!pending && !error && !items.length && <StatusMessage kind="empty">선택한 조건에 해당하는 점원이 없습니다.</StatusMessage>}
        <div aria-busy={pending} hidden={pending || Boolean(error)} className="staff-members">
          {items.map(staff => <article key={`${staff.id}:${revision}`}>
            <div className="staff-identity">
              <span className="item-glyph"><Icon name="user" /></span>
              <div className="min-w-0">
                <h3 className="font-bold">{staff.displayName}</h3>
                <p className="management-hint">{staff.loginId} · {stores?.find(store => store.id === staff.storeId)?.name ?? `점포 ${staff.storeId}`}</p>
              </div>
              <StatusBadge kind={staff.assignmentActive ? 'success' : 'warning'}>{staff.assignmentActive ? '활성 배정' : '배정 회수됨'}</StatusBadge>
            </div>
            <AssignmentEditor staff={staff} disabled={blocked} readOnly={!canEdit} onSave={apply}
              onManage={() => setSelectedId(staff.id)} />
          </article>)}
        </div>
      </EntryCard>
      {showCreate && <div id="staff-create" className="min-w-0">
        <StaffCreateForm account={account} stores={stores} onChanged={accountChanged} disabled={saving || accountPending || Boolean(selected)}
          onPendingChange={setAccountPending} />
      </div>}
    </div>
    {showAccountDialog && <DetailDialog icon={<Icon name="user" />} title="계정 관리"
      busy={accountPending} fallbackSelector="#staff-filter" onClose={() => setSelectedId(undefined)}>
      {managementStoreNotice}
      <div inert={error ? true : undefined}>
        <StaffAccountActions embedded account={account} staff={selected} onChanged={accountChanged} onPendingChange={setAccountPending} />
      </div>
      <FormError error={result?.refreshError} />
    </DetailDialog>}
  </section>
}

/** 회수와 복원은 한 점원의 소속 점포 안에서만 처리하고 복원 권한은 새로 선택한다. */
function AssignmentEditor({ staff, readOnly, disabled, onSave, onManage }) {
  const [dashboard, setDashboard] = useState(staff.assignmentActive && staff.canViewDashboard)
  const [receipt, setReceipt] = useState(staff.assignmentActive && staff.canCorrectReceipt)
  const [restore, setRestore] = useState(false)
  const [revoke, setRevoke] = useState(false)
  const body = { canViewDashboard: dashboard, canCorrectReceipt: receipt }
  const locked = (!staff.assignmentActive && !restore) || revoke
  return <fieldset disabled={disabled || readOnly} className="staff-permissions">
    <legend className="mb-1.5 text-sm font-semibold">{restore ? '복원할 권한 선택' : '개별 권한'}</legend>
    <div className="management-options">
      <label><input type="checkbox" checked={dashboard} disabled={locked}
        onChange={event => setDashboard(event.target.checked)} />대시보드 조회</label>
      <label><input type="checkbox" checked={receipt} disabled={locked}
        onChange={event => setReceipt(event.target.checked)} />실입고 정정</label>
    </div>
    {!readOnly && (revoke ? <>
      <p className="text-sm text-danger">배정을 회수하면 다음 요청부터 점포 접근이 차단되고 두 권한이 모두 해제됩니다. 회수할까요?</p>
      <div className="staff-controls">
        <Button secondary onClick={() => setRevoke(false)}>취소</Button>
        <Button danger onClick={() => { void onSave(() => revokeStaffAssignment(staff.id)) }}>회수 확인</Button>
      </div>
    </> : restore ? <>
      <p className="management-hint">원래 소속 점포로 복원합니다. 다른 점포로 변경할 수 없습니다.</p>
      <div className="staff-controls">
        <Button secondary onClick={() => { setRestore(false); setDashboard(false); setReceipt(false) }}>취소</Button>
        <Button onClick={() => { void onSave(() => restoreStaffAssignment(staff.id, body)) }}>복원 확인</Button>
      </div>
    </> : <div className="staff-controls">
      <Button secondary aria-haspopup="dialog" aria-label={`계정 관리: ${staff.displayName}`} onClick={onManage}>계정 관리</Button>
      {staff.assignmentActive ? <>
        <Button secondary onClick={() => setRevoke(true)}>배정 회수</Button>
        <Button disabled={disabled || (dashboard === staff.canViewDashboard && receipt === staff.canCorrectReceipt)}
          onClick={() => { void onSave(() => updateStaffPermissions(staff.id, body)) }}>권한 저장</Button>
      </> : <Button secondary onClick={() => setRestore(true)}>원래 점포로 복원</Button>}
    </div>)}
  </fieldset>
}
