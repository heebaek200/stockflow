import { t } from '../../i18n/index.js'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { useCallback, useEffect, useMemo, useState, useSyncExternalStore } from 'react'
import { routes } from '../../app/routes.js'
import { getStoreOnboarding, listStores } from '../../api/storeApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { Button } from '../../components/ui/Button.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { ThreeStorePicker } from '../../components/three/ThreeStorePicker.jsx'
import { toSceneStores } from '../../components/three/sceneLayout.js'
import { StoreCard } from './StoreCard.jsx'
import { markStoreSelected } from './storeSelectionState.js'
import { openStoreSelection } from './storeSelectionNavigation.js'
import { fetchAllPages } from '../../utils/pagination.js'

/** 점포 선택 화면의 카드와 3D 보기에 같은 전체 목록을 제공한다. */
function fetchStores(signal) {
  return fetchAllPages(listStores, {}, signal)
}

/** 점주가 소유 점포를 선택하거나 점포 등록 화면으로 이동한다. */
export function StoresPage({ account }) {
  if (account?.role !== 'OWNER') return <StatusMessage error>{t("storespage.storeManagementIsAvailableToOwnerAccounts")}</StatusMessage>
  return <StoreSelection key={account.accountId} account={account} />
}

/** 목록과 3D 보기가 같은 선택 상태와 진입 동작을 공유한다. */
function StoreSelection({ account }) {
  const [selectionError, setSelectionError] = useState()
  const [reloadKey, setReloadKey] = useState(0)
  const [webglAvailable, setWebglAvailable] = useState(null)
  const [focusedStoreId, setFocusedStoreId] = useState('')
  const [selectingStoreId, setSelectingStoreId] = useState('')
  const request = useMemo(() => createLatestRequest(fetchStores, {
    initialStatus: 'loading',
    isEmpty: stores => stores.length === 0,
  }), [account.accountId, reloadKey])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  const stores = state.data ?? []
  const { pending, error } = state
  const sceneStores = useMemo(() => toSceneStores(stores), [stores])
  const focusedStore = stores.find(store => String(store.id) === focusedStoreId)

  useEffect(() => {
    void request.load()
    return request.cancel
  }, [request])

  const updateWebglStatus = useCallback(available => setWebglAvailable(available), [])
  const focusStore = useCallback(storeId => setFocusedStoreId(String(storeId ?? '')), [])
  const openStore = useCallback(async storeId => {
    if (selectingStoreId) return
    const store = stores.find(candidate => String(candidate.id) === String(storeId))
    if (!store) return
    setSelectingStoreId(String(store.id))
    setSelectionError(undefined)
    try {
      await openStoreSelection(store.id, account.accountId, {
        loadChecklist: getStoreOnboarding,
        markSelected: markStoreSelected,
        navigate: path => window.location.assign(path),
      })
    } catch (failure) {
      setSelectionError(failure)
    } finally {
      setSelectingStoreId('')
    }
  }, [account, selectingStoreId, stores])

  const ready = !pending && !error
  const showScene = ready && stores.length > 0 && webglAvailable !== false
  return <section className="management-page">
    <header className="management-title">
      <h1 className="page-title">{t("layoutnavigation.selectStore")}</h1>
      {account.ownerContext?.entitlementState !== 'INACTIVE' && <a className="action action-primary" href={routes.newStore}>
        <Icon name="plus" size={16} />{t("staffcreateform.registerStore")}</a>}
    </header>
    {account.ownerContext?.entitlementState === 'INACTIVE' && <StatusMessage>{t("storespage.subscriptionExpiryRestrictsStoreRegistration") + " "}<a className="underline" href={routes.billing}>{t("storeonboardingguidepage.renewSubscription")}</a></StatusMessage>}
    <FormError error={selectionError} />
    <div className={showScene ? 'store-selection with-scene' : 'store-selection'}>
      {showScene && <EntryCard heading={t("storespage.threeDimensionalStoreView")} icon="grid">
        <ThreeStorePicker stores={sceneStores} focusedStoreId={focusedStoreId} onSelect={openStore} onFocusStore={focusStore} onStatus={updateWebglStatus} />
        <p id="store-keyboard-help" className="management-hint">{t("storespage.selectAStoreThenOpenItWithEnterOr")}</p>
      </EntryCard>}
      <EntryCard heading={t("storespage.myStores")} icon="store" tools={ready && <span className="management-count">{t("billingpanels.total") + " "}{stores.length}{t("accountsummary.stores")}</span>}>
        {pending && <StatusMessage kind="loading">{t("staffcreateform.loadingStores")}</StatusMessage>}
        <FormError error={error} />
        {error && <Button secondary onClick={() => setReloadKey(value => value + 1)}>{t("recommendationsettingspanel.reloadData")}</Button>}
        {ready && !stores.length && <StatusMessage kind="empty">{t("storespage.noStoresRegistered")}</StatusMessage>}
        {ready && stores.length > 0 && <>
          {webglAvailable === false && <StatusMessage warning>{t("storespage.threeDimensionalViewIsUnavailableContinueUsingTheStoreCards")}</StatusMessage>}
          <div className="store-choices">
            {stores.map(store => <StoreCard key={store.id} store={store} selected={focusedStoreId === String(store.id)}
              pending={selectingStoreId === String(store.id)} locked={Boolean(selectingStoreId)}
              onSelect={() => focusStore(store.id)} onOpen={() => { void openStore(store.id) }} />)}
          </div>
          <div className="management-actions">
            <span className="min-w-0 flex-1 text-sm" role="status">{focusedStore ? t("storespage.selected", { v0: focusedStore.name }) : t("storespage.selectAStoreToOpen")}</span>
            <Button disabled={!focusedStore || Boolean(selectingStoreId)} onClick={() => void openStore(focusedStore.id)}>
              {selectingStoreId ? t("storespage.checkingSetup") : t("storespage.openSelectedStore")}
            </Button>
          </div>
        </>}
      </EntryCard>
    </div>
  </section>
}
