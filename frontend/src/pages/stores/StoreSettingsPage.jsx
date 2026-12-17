import { useEffect, useState } from 'react'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { updateStore } from '../../api/storeApi.js'
import { TurnoverPanel } from './TurnoverPanel.jsx'
import { RecommendationSettingsPanel } from './RecommendationSettingsPanel.jsx'
import { StockAlertPanel } from './StockAlertPanel.jsx'
import { useStoreSettingsItems } from './useStoreSettingsItems.js'

/** 점포 기본 정보와 기능별 설정을 독립적으로 관리한다. */
export function StoreSettingsPage({ account, storeId, store, onStoreUpdated }) {
  return <StoreSettings key={storeId} account={account} storeId={storeId} store={store} onStoreUpdated={onStoreUpdated} />
}

function StoreSettings({ account, storeId, store, onStoreUpdated }) {
  const itemCatalog = useStoreSettingsItems(storeId, account?.role === 'OWNER')
  const [fields, setFields] = useState(() => fieldsFrom(store))
  const [saved, setSaved] = useState(false)
  const save = useRequestState()
  const canEdit = account?.ownerContext?.entitlementState !== 'INACTIVE'

  useEffect(() => {
    setFields(fieldsFrom(store))
  }, [store.id, store.name, store.areaCode, store.salesBand, store.sizeBand])

  useEffect(() => {
    setSaved(false)
  }, [store.id])

  function change(event) {
    setFields(current => ({ ...current, [event.target.name]: event.target.value }))
    setSaved(false)
  }

  async function submit(event) {
    event.preventDefault()
    const result = await save.run(() => updateStore(storeId, {
      name: fields.name.trim(), areaCode: fields.areaCode.trim() || null,
      salesBand: fields.salesBand.trim() || null, sizeBand: fields.sizeBand.trim() || null,
    }))
    if (result) { onStoreUpdated(result); setSaved(true) }
  }

  return (
    <section className="min-w-0 space-y-6">
      <div><p className="mb-2 text-sm font-semibold tracking-wide text-[#53745d]">STORE SETTINGS</p>
        <h1 className="page-title">기본 정보</h1><p className="mt-2 text-sm text-[#5d6f62]">점포명과 지역 정보를 관리합니다.</p></div>
      {saved && <StatusMessage>점포 정보를 저장했습니다.</StatusMessage>}
      <form className="panel grid gap-4 sm:grid-cols-2" onSubmit={submit}>
        <TextField label="점포 이름" name="name" type="text" required maxLength={100} value={fields.name} onChange={change} disabled={!canEdit || save.pending} error={save.error?.fields?.name} />
        <TextField label="지역 코드" name="areaCode" type="text" maxLength={64} value={fields.areaCode} onChange={change} disabled={!canEdit || save.pending} error={save.error?.fields?.areaCode} />
        <TextField label="매출 구간" name="salesBand" type="text" maxLength={32} value={fields.salesBand} onChange={change} disabled={!canEdit || save.pending} error={save.error?.fields?.salesBand} />
        <TextField label="매장 규모" name="sizeBand" type="text" maxLength={32} value={fields.sizeBand} onChange={change} disabled={!canEdit || save.pending} error={save.error?.fields?.sizeBand} />
        <FormError error={save.error} /><Button type="submit" disabled={!canEdit || save.pending}>점포 정보 저장</Button>
      </form>
      {account?.role === 'OWNER' && (
        <StockAlertPanel key={storeId} storeId={storeId} entitlement={account.ownerContext?.entitlementState} />
      )}
      <RecommendationSettingsPanel storeId={storeId} account={account} itemCatalog={itemCatalog} />
      <TurnoverPanel settings storeId={storeId} account={account} itemCatalog={itemCatalog} />
    </section>
  )
}

function fieldsFrom(store) {
  return { name: store.name ?? '', areaCode: store.areaCode ?? '', salesBand: store.salesBand ?? '', sizeBand: store.sizeBand ?? '' }
}
