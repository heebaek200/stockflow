import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { routes } from '../../app/routes.js'
import { getStoreOnboarding, listStores } from '../../api/storeApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { Button } from '../../components/ui/Button.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { ThreeStorePicker } from '../../components/three/ThreeStorePicker.jsx'
import { toSceneStores } from '../../components/three/sceneLayout.js'
import { STORES_PER_BLOCK } from '../../components/three/storeCityLayout.js'
import { StoreCard } from './StoreCard.jsx'
import { StoreFocusPanel } from './StoreFocusPanel.jsx'
import { useStoreDeletion } from './useStoreDeletion.js'
import { markStoreSelected } from './storeSelectionState.js'
import { openStoreSelection } from './storeSelectionNavigation.js'
import { fetchAllPages } from '../../utils/pagination.js'

/** 점포 선택 화면의 카드와 3D 보기에 같은 전체 목록을 제공한다. */
function fetchStores(signal) {
  return fetchAllPages(listStores, {}, signal)
}

/** 점주가 소유 점포를 선택하거나 점포 등록 화면으로 이동한다. */
export function StoresPage({ account }) {
  if (account?.role !== 'OWNER') return <StatusMessage error>점포 관리는 점주 계정에서 이용할 수 있습니다.</StatusMessage>
  return <StoreSelection key={account.accountId} account={account} />
}

/** 목록과 3D 보기가 같은 선택 상태와 진입 동작을 공유한다. */
function StoreSelection({ account }) {
  const [selectionError, setSelectionError] = useState()
  const [reloadKey, setReloadKey] = useState(0)
  const [webglAvailable, setWebglAvailable] = useState(null)
  const [focusedStoreId, setFocusedStoreId] = useState('')
  const [focusPanelOpen, setFocusPanelOpen] = useState(false)
  const [selectingStoreId, setSelectingStoreId] = useState('')
  const selectionRef = useRef(null)
  const openingStoreRef = useRef(false)
  const removal = useStoreDeletion(account.accountId, account.accountId)
  const locked = Boolean(selectingStoreId) || removal.pending
  const onboardingComplete = account.ownerContext?.onboardingComplete === true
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
  const focusStore = useCallback(storeId => {
    setFocusedStoreId(String(storeId ?? ''))
    setFocusPanelOpen(storeId != null)
  }, [])
  const closeFocusPanel = useCallback(() => setFocusPanelOpen(false), [])
  useEffect(() => {
    if (webglAvailable !== null) return
    // 로딩 중 이동 키로 선택하면 초점이 body에 남아 선택 영역의 blur가 발생하지 않는다.
    function closeOnExternalFocus(event) {
      if (!selectionRef.current?.contains(event.target)) closeFocusPanel()
    }
    document.addEventListener('focusin', closeOnExternalFocus)
    return () => document.removeEventListener('focusin', closeOnExternalFocus)
  }, [webglAvailable, closeFocusPanel])

  const openStore = useCallback(async storeId => {
    if (locked || openingStoreRef.current) return
    const store = stores.find(candidate => String(candidate.id) === String(storeId))
    if (!store) return
    openingStoreRef.current = true
    const targetId = String(store.id)
    setFocusedStoreId(targetId)
    setSelectingStoreId(targetId)
    setSelectionError(undefined)
    try {
      await openStoreSelection(store.id, account.accountId, {
        onboardingComplete,
        loadChecklist: getStoreOnboarding,
        markSelected: markStoreSelected,
        navigate: path => window.location.assign(path),
      })
    } catch (failure) {
      setSelectionError(failure)
    } finally {
      openingStoreRef.current = false
      setSelectingStoreId('')
    }
  }, [account.accountId, locked, onboardingComplete, stores])

  /** 확인한 카드만 목록에서 제거해 다른 점포의 초점과 3D 보기를 유지한다. */
  async function removeStore(store) {
    if (locked || !store.deletable) return
    const removed = await removal.remove(store.id, store.name, failure => {
      if (failure.status === 404) {
        setSelectionError(failure)
        setFocusedStoreId(current => current === String(store.id) ? '' : current)
        setReloadKey(value => value + 1)
        return
      }
      request.setData(stores.map(item => item.id === store.id ? { ...item, deletable: false } : item))
    })
    if (!removed) return
    setSelectionError(undefined)
    setFocusedStoreId(current => current === String(store.id) ? '' : current)
    request.setData(stores.filter(candidate => candidate.id !== store.id))
  }

  const ready = !pending && !error
  const showScene = ready && stores.length > 0 && webglAvailable !== false
  return <section className="management-page">
    <header className="management-title">
      <h1 className="page-title">점포 선택</h1>
      {account.ownerContext?.entitlementState !== 'INACTIVE' && <a className="action action-primary" href={routes.newStore}>
        <Icon name="plus" size={16} />점포 등록</a>}
    </header>
    {account.ownerContext?.entitlementState === 'INACTIVE' && <StatusMessage>이용권 만료로 점포 등록이 제한됩니다. <a className="underline" href={routes.billing}>이용권 재결제</a></StatusMessage>}
    <FormError error={selectionError} />
    <div ref={selectionRef} className="store-selection" onBlur={event => {
      if (openingStoreRef.current && !event.relatedTarget && event.target.disabled) return
      // 카드의 열기 버튼으로 초점을 옮길 때 정보창을 유지해 누르는 도중 카드 위치가 바뀌지 않게 한다.
      if (!event.currentTarget.contains(event.relatedTarget)) closeFocusPanel()
    }}>
      {showScene && <section className="store-selection-scene" aria-label="3D 점포 보기">
        <div className="relative min-w-0">
          <ThreeStorePicker stores={sceneStores} focusedStoreId={focusedStoreId} cityLayout focusOnNavigationKeys
            selectionLocked={locked} onSelect={openStore} onFocusStore={focusStore} onOverview={closeFocusPanel}
            onStatus={updateWebglStatus}
            focusPanel={webglAvailable && focusPanelOpen && focusedStore && <StoreFocusPanel key={focusedStoreId}
              store={focusedStore} onboardingComplete={onboardingComplete}
              locked={locked} opening={selectingStoreId === focusedStoreId}
              onOpen={() => { void openStore(focusedStore.id) }} />} />
        </div>
        <p id="store-keyboard-help" className="management-hint">
          전체 보기에서 모델을 눌러 점포를 고르세요. 확대하면 좌우 버튼이나 스와이프로 점포를 바꿀 수 있습니다.
          {sceneStores.length > STORES_PER_BLOCK && ' 점포가 6곳을 넘으면 이전·다음 판 버튼으로도 이동할 수 있습니다.'}
          {' 방향키·WASD·Home·End로 점포를 고르고 Esc로 전체 보기를 열 수 있습니다. 점포를 고른 뒤 Enter·Space 또는 장면 아래 ‘점포 열기’를 누르세요.'}
        </p>
      </section>}
      <EntryCard heading="내 점포" icon="store" tools={ready && <span className="management-count">총 {stores.length}곳</span>}>
        {pending && <StatusMessage kind="loading">점포 목록을 불러오는 중입니다.</StatusMessage>}
        <FormError error={error} />
        {error && <Button secondary onClick={() => setReloadKey(value => value + 1)}>다시 불러오기</Button>}
        {ready && !stores.length && <StatusMessage kind="empty">등록된 점포가 없습니다.</StatusMessage>}
        {ready && stores.length > 0 && <>
          {webglAvailable === false && <StatusMessage warning>3D 표시를 사용할 수 없습니다. 아래 점포 카드에서 계속 진행할 수 있습니다.</StatusMessage>}
          <div className="store-choices">
            {stores.map(store => <StoreCard key={store.id} store={store} selected={focusedStoreId === String(store.id)}
              pending={selectingStoreId === String(store.id)} locked={locked}
              deleting={removal.pending && removal.targetId === store.id}
              deletionError={removal.targetId === store.id ? removal.error : undefined}
              onDelete={() => removeStore(store)}
              onSelect={() => focusStore(store.id)} onOpen={() => { void openStore(store.id) }} />)}
          </div>
          <div className="management-actions">
            <span className="min-w-0 flex-1 text-sm" role="status">{focusedStore ? `${focusedStore.name} 선택됨` : '열 점포를 선택해 주세요.'}</span>
            <Button disabled={!focusedStore || locked} onClick={() => void openStore(focusedStore.id)}>
              {selectingStoreId ? '설정 확인 중…' : '선택 점포 열기'}
            </Button>
          </div>
        </>}
      </EntryCard>
    </div>
  </section>
}
