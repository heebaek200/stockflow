import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { useEffect, useRef, useState } from 'react'
import { FormError } from '../../components/forms/FormError.jsx'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StoreFields } from './StoreFields.jsx'
import { routes } from '../../app/routes.js'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { updateStore } from '../../api/storeApi.js'
import { TurnoverPanel } from './TurnoverPanel.jsx'
import { RecommendationSettingsPanel } from './RecommendationSettingsPanel.jsx'
import { StockAlertPanel } from './StockAlertPanel.jsx'
import { useStoreSettingsItems } from './useStoreSettingsItems.js'

const sections = catalog([
  ['store-info', fixed("storecreatepage.basicInformation"), 'store'], ['stock-alerts', fixed("stockalertpanel.stockNotifications"), 'alert'],
  ['reorder-settings', fixed("storesettingspage.itemRecommendations"), 'spark'], ['season-settings', fixed("recommendationsettingspanel.season"), 'calendar'], ['turnover-settings', fixed("storesettingspage.turnover"), 'cycle'],
])

/** 점포 기본 정보와 기능별 설정을 독립적으로 관리한다. */
export function StoreSettingsPage({ account, storeId, store, onStoreUpdated }) {
  if (account?.role !== 'OWNER') return <StatusMessage error>{t("storesettingspage.storeSettingsAreAvailableToOwnersOnly")}</StatusMessage>
  return <StoreSettings key={storeId} account={account} storeId={storeId} store={store} onStoreUpdated={onStoreUpdated} />
}

function StoreSettings({ account, storeId, store, onStoreUpdated }) {
  const itemCatalog = useStoreSettingsItems(storeId, account?.role === 'OWNER')
  const [fields, setFields] = useState(() => fieldsFrom(store))
  const [saved, setSaved] = useState(false)
  const save = useRequestState()
  const entitlement = account.ownerContext?.entitlementState
  const canEdit = ['ACTIVE', 'NOT_PURCHASED'].includes(entitlement)
  useSettingsAnchor(itemCatalog.pending)

  useEffect(() => {
    setFields(fieldsFrom(store))
  }, [store.id, store.name, store.areaCode, store.salesBand, store.sizeBand])

  useEffect(() => {
    setSaved(false)
  }, [store.id])

  function change(event) {
    save.clearError()
    setFields(current => ({ ...current, [event.target.name]: event.target.value }))
    setSaved(false)
  }

  async function submit(event) {
    event.preventDefault()
    if (!canEdit || save.pending) return
    setSaved(false)
    const result = await save.run(() => updateStore(storeId, {
      name: fields.name.trim(), areaCode: fields.areaCode.trim() || null,
      salesBand: fields.salesBand.trim() || null, sizeBand: fields.sizeBand.trim() || null,
    }))
    if (result) { onStoreUpdated(result); setSaved(true) }
  }

  return <section className="management-page store-settings">
    <header className="management-title">
      <h1 className="page-title">{t("layoutnavigation.storeSettings")}</h1>
      <a className="management-link" href={routes.storeOnboarding(storeId)}><Icon name="checklist" size={16} />{t("layoutnavigation.initialSetupGuide")}</a>
    </header>
    <nav className="settings-nav" aria-label={t("storesettingspage.goToStoreSettings")}>
      {sections.map(([id, label, icon]) => <a key={id} href={'#' + id}><Icon name={icon} size={16} />{label}</a>)}
    </nav>
    <div className="store-basics">
      <EntryCard heading={t("storecreatepage.basicInformation")} icon="store" id="store-info">
        <form className="entry-form" onSubmit={submit}>
          <StoreFields values={fields} onChange={change} errors={save.error?.fields} disabled={!canEdit || save.pending} />
          <FormError error={save.error} />
          {!canEdit && <StatusMessage>{t("storesettingspage.storeInformationIsReadOnlyWithTheCurrentSubscription")}</StatusMessage>}
          {saved && <StatusMessage kind="success">{t("storesettingspage.storeInformationSaved")}</StatusMessage>}
          {canEdit && <div className="management-actions"><Button type="submit" disabled={save.pending}>
            {save.pending ? t("ownerboardpage.saving") : t("storesettingspage.saveStoreInformation")}
          </Button></div>}
        </form>
      </EntryCard>
      <StockAlertPanel storeId={storeId} entitlement={entitlement} />
    </div>
    <RecommendationSettingsPanel storeId={storeId} account={account} itemCatalog={itemCatalog} />
    <TurnoverPanel settings storeId={storeId} account={account} itemCatalog={itemCatalog} />
  </section>
}

/** 첫 진입 링크는 설정을 그린 뒤 한 번만 따라간다. 먼저 스크롤하거나 입력한 사용자의 위치는 유지한다. */
function useSettingsAnchor(loadingItems) {
  const target = useRef()
  useEffect(() => {
    const id = location.hash.slice(1)
    if (!sections.some(([key]) => key === id)) return
    target.current = document.getElementById(id)
    const skip = () => { target.current = undefined }
    const events = ['wheel', 'touchstart', 'pointerdown', 'keydown', 'hashchange']
    events.forEach(name => window.addEventListener(name, skip, { passive: true }))
    return () => events.forEach(name => window.removeEventListener(name, skip))
  }, [])
  useEffect(() => {
    if (!target.current || (loadingItems && !['store-info', 'stock-alerts'].includes(target.current.id))) return
    target.current.scrollIntoView?.({ block: 'start' })
    target.current = undefined
  }, [loadingItems])
}

function fieldsFrom(store) {
  return { name: store.name ?? '', areaCode: store.areaCode ?? '', salesBand: store.salesBand ?? '', sizeBand: store.sizeBand ?? '' }
}
