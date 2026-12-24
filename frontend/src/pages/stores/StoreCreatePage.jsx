import { useState } from 'react'
import { routes } from '../../app/routes.js'
import { createStore, listStores } from '../../api/storeApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { StoreFields, storeFormError, validateStoreName } from './StoreFields.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { markStoreSelected } from './storeSelectionState.js'

/** 첫 점포 등록 후 첫 설정으로, 추가 점포 등록 후 점포 선택으로 이동한다. */
export function StoreCreatePage({ account }) {
  const [created, setCreated] = useState(false)
  const request = useRequestState()
  const error = storeFormError(request.error)
  const canCreate = account?.role === 'OWNER' && account.ownerContext?.entitlementState !== 'INACTIVE'

  async function submit(event) {
    event.preventDefault()
    if (!canCreate || request.pending || created) return
    const values = new FormData(event.currentTarget)
    const name = request.validate(() => validateStoreName(String(values.get('name') ?? '')))
    if (!name) return
    const optional = name => String(values.get(name) ?? '').trim() || null
    const result = await request.run(() => createStore({
      name, areaCode: optional('areaCode'),
      salesBand: optional('salesBand'), sizeBand: optional('sizeBand'),
    }))
    if (!result) return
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
        <StoreFields onChange={request.clearError} errors={error?.fields} disabled={!canCreate || request.pending || created} />
        <FormError error={error} />
        <div className="management-actions">
          <a className="action action-secondary" href={routes.stores}>취소</a>
          <Button type="submit" disabled={!canCreate || request.pending || created}>{request.pending ? '등록 중…' : '등록'}</Button>
        </div>
      </form>
    </EntryCard>
  </section>
}
