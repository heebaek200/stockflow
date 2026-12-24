import { useEffect, useRef, useState } from 'react'
import { FormError } from '../../components/forms/FormError.jsx'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StoreFields, storePayload, storeFormError, validateStoreName } from './StoreFields.jsx'
import { routes } from '../../app/routes.js'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { useStoreDeletion } from './useStoreDeletion.js'
import { getStore, updateStore } from '../../api/storeApi.js'
import { TurnoverPanel } from './TurnoverPanel.jsx'
import { RecommendationSettingsPanel } from './RecommendationSettingsPanel.jsx'
import { StockAlertPanel } from './StockAlertPanel.jsx'
import { useStoreSettingsItems } from './useStoreSettingsItems.js'
import { AccessErrorNotice, EntitlementNotice } from '../AccessErrorPage.jsx'

const sections = [
  ['store-info', '기본 정보', 'store'], ['stock-alerts', '재고 알림', 'alert'],
  ['reorder-settings', '품목 추천', 'spark'], ['season-settings', '시즌', 'calendar'], ['turnover-settings', '회전율', 'cycle'],
]

/** 점포 기본 정보와 기능별 설정을 독립적으로 관리한다. */
export function StoreSettingsPage({ account, storeId, store, onStoreUpdated }) {
  if (account?.role !== 'OWNER') return <StatusMessage error>점포 설정은 점주만 이용할 수 있습니다.</StatusMessage>
  return <StoreSettings key={storeId} account={account} storeId={storeId} store={store} onStoreUpdated={onStoreUpdated} />
}

function StoreSettings({ account, storeId, store, onStoreUpdated }) {
  const itemCatalog = useStoreSettingsItems(storeId, account?.role === 'OWNER')
  const [fields, setFields] = useState(() => fieldsFrom(store))
  const [saved, setSaved] = useState(false)
  const save = useRequestState()
  const removal = useStoreDeletion(account.accountId, storeId)
  const [deletable, setDeletable] = useState(store.deletable === true)
  const checkVersion = useRef(0)
  const error = storeFormError(save.error)
  const entitlement = account.ownerContext?.entitlementState
  const canEdit = ['ACTIVE', 'NOT_PURCHASED'].includes(entitlement)
    && !['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(save.error?.code)
  useSettingsAnchor(itemCatalog.pending)

  useEffect(() => {
    setFields(fieldsFrom(store))
  }, [store.id, store.name, store.areaCode, store.salesBand, store.sizeBand])

  useEffect(() => {
    setSaved(false)
  }, [store.id])

  function change({ target: { name, value } }) {
    save.clearError()
    setFields(current => ({ ...current, [name]: value }))
    setSaved(false)
  }

  async function submit(event) {
    event.preventDefault()
    if (!canEdit || save.pending || removal.pending) return
    setSaved(false)
    const name = save.validate(() => validateStoreName(fields.name))
    if (!name) return
    const version = checkVersion.current
    const result = await save.run(() => updateStore(storeId, storePayload(name, fields)))
    if (result) {
      // 저장 중 알림·시즌 설정을 다시 조회했다면 그 판정을 유지한다.
      if (version === checkVersion.current) {
        checkVersion.current++
        removal.clearError()
        setDeletable(result.deletable === true)
      }
      onStoreUpdated(result)
      setSaved(true)
    }
  }

  /** 알림·시즌 저장 뒤 삭제 가능 여부만 갱신해 편집 중인 기본 정보는 보존한다. */
  async function refreshDeletion() {
    const version = ++checkVersion.current
    removal.clearError()
    setDeletable(false)
    try {
      const latest = await getStore(storeId)
      if (version === checkVersion.current) setDeletable(latest.deletable === true)
    } catch { /* 조회할 수 없으면 삭제 동작을 노출하지 않는다. */ }
  }

  /** 등록·수정과 달리 만료 점주도 삭제할 수 있다. */
  async function removeStore() {
    if (!deletable || save.pending || removal.pending) return
    const removed = await removal.remove(storeId, store.name, () => {
      checkVersion.current++
      setDeletable(false)
    })
    if (removed) window.location.replace(routes.stores)
  }

  return <section className="management-page store-settings">
    <header className="management-title">
      <h1 className="page-title">점포 설정</h1>
      <a className="management-link" href={routes.storeOnboarding(storeId)}><Icon name="checklist" size={16} />첫 설정 안내</a>
    </header>
    <nav className="settings-nav" aria-label="점포 설정 바로가기">
      {sections.map(([id, label, icon]) => <a key={id} href={'#' + id}><Icon name={icon} size={16} />{label}</a>)}
    </nav>
    <div className="store-basics">
      <EntryCard heading="기본 정보" icon="store" id="store-info">

        <form className="entry-form" onSubmit={submit} noValidate>
          <StoreFields
              values={fields}
              onChange={change}
              errors={error?.fields}
              disabled={!canEdit || save.pending || removal.pending}
          />

          {!['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(save.error?.code) && (
              <FormError error={error} />
          )}
          {save.error?.code === 'ENTITLEMENT_REQUIRED' && (
              <EntitlementNotice account={account} expired error={save.error} />
          )}
          {save.error?.code === 'ACCESS_DENIED' && (
              <AccessErrorNotice error={save.error} account={account} />
          )}
          {!canEdit && !save.error && (
              <EntitlementNotice
                  account={account}
                  expired={entitlement === 'INACTIVE'}
              />
          )}

          {saved && <StatusMessage kind="success">점포 정보를 저장했습니다.</StatusMessage>}
          {canEdit && (
              <div className="management-actions">
                <Button type="submit" disabled={save.pending || removal.pending}>
                  {save.pending ? '저장 중…' : '점포 정보 저장'}
                </Button>
              </div>
          )}
        </form>
      </EntryCard>
      <StockAlertPanel storeId={storeId} entitlement={entitlement} onSaved={refreshDeletion} />
    </div>
    <RecommendationSettingsPanel storeId={storeId} account={account} itemCatalog={itemCatalog} onSeasonsSaved={refreshDeletion} />
    <TurnoverPanel settings storeId={storeId} account={account} itemCatalog={itemCatalog} />
    <FormError error={removal.error} />
    {deletable && <EntryCard heading="점포 삭제" icon="store">
      <p className="management-hint">재고 알림이 기본값이고 점포 정보와 등록 기록만 남아 있을 때 삭제할 수 있습니다.</p>
      <div className="management-actions">
        <Button danger disabled={save.pending || removal.pending} onClick={removeStore}>
          {removal.pending ? '삭제 중…' : '점포 삭제'}
        </Button>
      </div>
    </EntryCard>}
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
