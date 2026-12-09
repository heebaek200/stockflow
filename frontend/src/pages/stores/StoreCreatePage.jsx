import { useState } from 'react'
import { routes } from '../../app/routes.js'
import { createStore, listStores } from '../../api/storeApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { markStoreSelected } from './storeSelectionState.js'
import { markStoreOnboardingPending } from './storeOnboardingState.js'

/** Issue #33에서 지정한 점포 등록 경로다. */
export function StoreCreatePage({ account }) {
  const [created, setCreated] = useState(false)
  const request = useRequestState()
  const canCreate = account?.role === 'OWNER' && account.ownerContext?.entitlementState !== 'INACTIVE'

  async function submit(event) {
    event.preventDefault()
    const values = new FormData(event.currentTarget)
    const optional = name => String(values.get(name) ?? '').trim() || null
    const result = await request.run(() => createStore({
      name: String(values.get('name') ?? '').trim(), areaCode: optional('areaCode'),
      salesBand: optional('salesBand'), sizeBand: optional('sizeBand'),
    }))
    if (!result) return
    setCreated(true)
    markStoreOnboardingPending(account.accountId, result.id)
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

  return (
    <section className="space-y-6">
      <div><p className="mb-2 text-sm font-semibold tracking-wide text-[#53745d]">STORE MANAGEMENT</p>
        <h1 className="page-title">점포 등록</h1><p className="mt-2 text-sm text-[#5d6f62]">새 점포의 기본 정보를 입력해 주세요.</p></div>
      {created && <p role="status">점포 등록을 완료했습니다. 목록으로 이동합니다.</p>}
      <form className="panel grid gap-4 sm:grid-cols-2" onSubmit={submit}>
        <TextField label="점포 이름" name="name" type="text" required maxLength={100} disabled={!canCreate || request.pending} error={request.error?.fields?.name} />
        <TextField label="상권 지역 코드" name="areaCode" type="text" maxLength={64} disabled={!canCreate || request.pending} error={request.error?.fields?.areaCode} />
        <TextField label="매출 구간" name="salesBand" type="text" maxLength={32} disabled={!canCreate || request.pending} error={request.error?.fields?.salesBand} />
        <TextField label="매장 규모" name="sizeBand" type="text" maxLength={32} disabled={!canCreate || request.pending} error={request.error?.fields?.sizeBand} />
        <FormError error={request.error} />
        <div className="flex items-center gap-4"><Button type="submit" disabled={!canCreate || request.pending || created}>{request.pending ? '등록 중…' : '등록'}</Button>
          <a className="text-sm font-semibold text-[#204d35] underline" href={routes.stores}>취소</a></div>
      </form>
    </section>
  )
}
