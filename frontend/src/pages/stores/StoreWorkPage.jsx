import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { useCallback, useMemo, useState } from 'react'
import { ThreeStorePicker } from '../../components/three/ThreeStorePicker.jsx'
import { toSceneStores } from '../../components/three/sceneLayout.js'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'

const WORK_ACTIONS = catalog([
  ['receipts', 'incoming', fixed("storeworkpage.recordGoodsReceipt"), fixed("storeworkpage.enterQuantitiesActuallyReceived")],
  ['sales', 'receipt', fixed("storeworkpage.recordSale"), fixed("storeworkpage.enterSalesQuantityAndAmount")],
  ['issues', 'outgoing', fixed("storeworkpage.recordStockIssue"), fixed("storeworkpage.recordConsumptionWasteOrLoss")],
  ['stocktakes', 'checklist', fixed("itemstockpanel.enterStocktake"), fixed("storeworkpage.checkPhysicalStock")],
  ['handover-posts', 'message', fixed("layoutnavigation.handoverBoard"), fixed("storeworkpage.checkShiftHandoverNotes")],
  ['items', 'box', fixed("layoutnavigation.itemsAndStock"), fixed("storeworkpage.viewStockByItem")],
])

/** 현재 계정의 배정 점포명과 이용 가능한 업무 진입 경로를 표시한다. */
export function StoreWorkPage({ account, storeId }) {
  const [webglAvailable, setWebglAvailable] = useState(null)
  const assignedStoreId = account?.staffContext?.storeId ?? storeId
  const storeName = account?.entitlementActive && String(account.staffContext?.storeId ?? '') === String(storeId)
    ? account.staffContext?.storeName : undefined
  const sceneStores = useMemo(() => toSceneStores([
    { id: assignedStoreId, name: storeName ?? t("storeworkpage.assignedStore") },
  ]), [assignedStoreId, storeName])
  const updateWebglStatus = useCallback(available => setWebglAvailable(available), [])

  return <section className="management-page" aria-labelledby="staff-work-title">
    <h1 id="staff-work-title" className="page-title">{t("layoutnavigation.staffOperations")}</h1>
    <nav className="task-tiles" aria-label={t("storeworkpage.staffOperationsMenu")}>
      {WORK_ACTIONS.map(([path, icon, label, description]) => <a key={path} aria-label={label}
        href={`/stores/${assignedStoreId}/${path}`}>
        <span className="item-glyph"><Icon name={icon} size={21} /></span>
        <span><strong>{label}</strong><small>{description}</small></span>
        <Icon name="right" size={16} />
      </a>)}
    </nav>
    <EntryCard heading={t("storeworkpage.assignedStore")} icon="store" tools={<span className="management-count">{storeName ?? t("storeworkpage.assignedStoreVerificationRequired")}</span>}>
      {webglAvailable === false
        ? <StatusMessage warning>{t("storeworkpage.threeDimensionalViewUnavailableAssignedStoreDetailsAndOperationMenus")}</StatusMessage>
        : <ThreeStorePicker stores={sceneStores} selectable={false} onStatus={updateWebglStatus} />}
    </EntryCard>
  </section>
}
