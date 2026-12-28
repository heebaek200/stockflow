import { t } from '../../i18n/index.js'
import { useState } from 'react'
import { routes } from '../../app/routes.js'
import { createStore, listStores } from '../../api/storeApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { StoreFields } from './StoreFields.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { markStoreSelected } from './storeSelectionState.js'

/** 첫 점포 등록 후 첫 설정으로, 추가 점포 등록 후 점포 선택으로 이동한다. */
export function StoreCreatePage({ account }) {
  const [created, setCreated] = useState(false)
  const request = useRequestState()
  const canCreate = account?.role === 'OWNER' && account.ownerContext?.entitlementState !== 'INACTIVE'

  async function submit(event) {
    event.preventDefault()
    if (!canCreate || request.pending || created) return
    const values = new FormData(event.currentTarget)
    const optional = name => String(values.get(name) ?? '').trim() || null
    const result = await request.run(() => createStore({
      name: String(values.get('name') ?? '').trim(), areaCode: optional('areaCode'),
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
    <h1 className="page-title">{t("staffcreateform.registerStore")}</h1>
    <EntryCard heading={t("storecreatepage.basicInformation")} icon="store">
      {!canCreate && <StatusMessage>{t("storecreatepage.storeRegistrationRequiresOwnerPermissionsAndAnEligibleSubscription")}</StatusMessage>}
      {created && <StatusMessage kind="success">{t("storecreatepage.storeRegisteredMovingToTheNextPage")}</StatusMessage>}
      <form className="entry-form" onSubmit={submit}>
        <p className="management-hint">{t("storecreatepage.storeNameIsRequiredOtherDetailsCanBeEntered")}</p>
        <StoreFields errors={request.error?.fields} disabled={!canCreate || request.pending || created} />
        <FormError error={request.error} />
        <div className="management-actions">
          <a className="action action-secondary" href={routes.stores}>{t("dialogs.cancel")}</a>
          <Button type="submit" disabled={!canCreate || request.pending || created}>{request.pending ? t("storecreatepage.registering") : t("purchasepages.register")}</Button>
        </div>
      </form>
    </EntryCard>
  </section>
}
