import { useState } from 'react'
import { getSessionSnapshot } from '../../auth/session.js'
import { readStoreDraft, saveStoreDraft } from './storeDraft.js'
import { routes } from '../../app/routes.js'
import { createStore, listStores } from '../../api/storeApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { StoreFields, storePayload, storeFormError, validateStoreName } from './StoreFields.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { markStoreSelected } from './storeSelectionState.js'

/** 등록 API가 명시한 상태와 오류 코드가 일치할 때만 등록 거절로 확정한다. */
function isRegistrationRejected({ status, code }) {
  return (status === 400 && ['INVALID_REQUEST', 'VALIDATION_FAILED'].includes(code))
    || (status === 401 && code === 'UNAUTHENTICATED')
    || (status === 403 && ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(code))
}

/** 첫 점포 등록 후 첫 설정으로, 추가 점포 등록 후 점포 선택으로 이동한다. */
export function StoreCreatePage({ account }) {
  const generation = getSessionSnapshot().generation
  return <Registration key={`${account.accountId}:${generation}`} account={account} generation={generation} />
}

/** 입력과 요청 결과를 계정 변경 전까지 같은 탭에 보관한다. */
function Registration({ account, generation }) {
  const [draft, setDraft] = useState(() => readStoreDraft(account.accountId, generation))
  const [created, setCreated] = useState(false)
  const request = useRequestState()
  const error = storeFormError(request.error)
  const canCreate = account?.role === 'OWNER' && account.ownerContext?.entitlementState !== 'INACTIVE'

  function remember(next) {
    if (getSessionSnapshot().generation !== generation || getSessionSnapshot().status !== 'authenticated') return
    saveStoreDraft(next)
    setDraft(next)
  }

  function change({ target }) {
    request.clearError()
    remember({ ...draft, fields: { ...draft.fields, [target.name]: target.value } })
  }

  async function submit(event) {
    event.preventDefault()
    if (!canCreate || request.pending || created) return
    const name = request.validate(() => validateStoreName(draft.fields.name))
    if (!name) return
    remember({ ...draft, uncertain: true })
    const result = await request.run(async () => {
      try {
        return await createStore(storePayload(name, draft.fields))
      } catch (failure) {
        if (isRegistrationRejected(failure)) remember({ ...draft, uncertain: false })
        throw failure
      }
    })
    if (result?.id == null) return
    saveStoreDraft(null)
    setCreated(true)
    try {
      const page = await listStores({ page: 0, size: 100 })
      if (page.totalElements === 1) {
        markStoreSelected(account.accountId, result.id)
        window.location.assign(routes.storeOnboarding(result.id))
        return
      }
    } catch { /* 점포 생성은 성공했으므로 목록 화면으로 이동해 새로고침한다. */ }
    window.location.assign(routes.stores)
  }

  return <section className="management-page">
    <h1 className="page-title">점포 등록</h1>
    <EntryCard heading="기본 정보" icon="store">
      {!canCreate && <StatusMessage>점포 등록에는 점주 권한과 설정 가능한 이용권 상태가 필요합니다.</StatusMessage>}
      {created && <StatusMessage kind="success">점포를 등록했습니다. 다음 화면으로 이동합니다.</StatusMessage>}
      <form className="entry-form" onSubmit={submit} noValidate>
        <p className="management-hint">점포 이름은 필수입니다. 나머지 정보는 점포 설정에서 나중에 입력할 수 있습니다.</p>
        {draft.uncertain && !request.pending && !created && <StatusMessage warning>
          등록 결과를 확인하지 못했습니다. 다시 등록하기 전에 <a className="underline" href={routes.stores}>점포 목록</a>을 확인해 주세요.
        </StatusMessage>}
        <StoreFields values={draft.fields} onChange={change} errors={error?.fields} disabled={!canCreate || request.pending || created} />
        <FormError error={error} />
        <div className="management-actions">
          <Button secondary disabled={request.pending || created} onClick={() => {
            saveStoreDraft(null)
            window.location.assign(routes.stores)
          }}>취소</Button>
          <Button type="submit" disabled={!canCreate || request.pending || created}>{request.pending ? '등록 중…' : '등록'}</Button>
        </div>
      </form>
    </EntryCard>
  </section>
}
