import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { useCallback, useEffect, useMemo, useState } from 'react'
import { routes } from '../../app/routes.js'
import { getStoreOnboarding, listStores } from '../../api/storeApi.js'
import { Button } from '../../components/ui/Button.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { ThreeStorePicker } from '../../components/three/ThreeStorePicker.jsx'
import { toSceneStores } from '../../components/three/sceneLayout.js'
import { StoreCard } from './StoreCard.jsx'
import { markStoreSelected } from './storeSelectionState.js'
import { openStoreSelection } from './storeSelectionNavigation.js'
import { assertAllPagesAccessible } from '../../utils/pagination.js'

async function fetchStores(signal) {
  const first = await listStores({ page: 0, size: 100, signal })
  let items = first.items ?? []
  assertAllPagesAccessible(first.totalElements ?? items.length, first.size)
  const count = Math.ceil((first.totalElements ?? items.length) / first.size)
  for (let page = 1; page < count; page += 1) items = items.concat((await listStores({ page, size: first.size, signal })).items ?? [])
  return items
}

/** 점주가 소유 점포를 선택하거나 점포 등록 화면으로 이동한다. */
export function StoresPage({ account }) {
  if (account?.role !== 'OWNER') return <StatusMessage error>점포 관리는 점주 계정에서 이용할 수 있습니다.</StatusMessage>
  return <StoreSelection key={account.accountId} account={account} />
}

/** 목록과 3D 보기가 같은 선택 상태와 진입 동작을 공유한다. */
function StoreSelection({ account }) {
  const [stores, setStores] = useState([])
  const [pending, setPending] = useState(true)
  const [error, setError] = useState()
  const [selectionError, setSelectionError] = useState()
  const [reloadKey, setReloadKey] = useState(0)
  const [webglAvailable, setWebglAvailable] = useState(null)
  const [focusedStoreId, setFocusedStoreId] = useState('')
  const [selectingStoreId, setSelectingStoreId] = useState('')
  const sceneStores = useMemo(() => toSceneStores(stores), [stores])
  const focusedStore = stores.find(store => String(store.id) === focusedStoreId)

  const load = useCallback(async signal => {
    setPending(true); setError(undefined)
    try { const result = await fetchStores(signal); if (!signal.aborted) setStores(result) }
    catch (failure) { if (!signal.aborted) setError(failure) }
    finally { if (!signal.aborted) setPending(false) }
  }, [])
  useEffect(() => {
    const controller = new AbortController()
    void load(controller.signal)
    return () => controller.abort()
  }, [load, reloadKey])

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
      <h1 className="page-title">점포 선택</h1>
      {account.ownerContext?.entitlementState !== 'INACTIVE' && <a className="action action-primary" href={routes.newStore}>
        <Icon name="plus" size={16} />점포 등록</a>}
    </header>
    {account.ownerContext?.entitlementState === 'INACTIVE' && <StatusMessage>이용권 만료로 점포 등록이 제한됩니다. <a className="underline" href={routes.billing}>이용권 재결제</a></StatusMessage>}
    <FormError error={selectionError} />
    <div className={showScene ? 'store-selection with-scene' : 'store-selection'}>
      {showScene && <EntryCard heading="3D 점포 보기" icon="grid">
        <ThreeStorePicker stores={sceneStores} focusedStoreId={focusedStoreId} onSelect={openStore} onFocusStore={focusStore} onStatus={updateWebglStatus} />
        <p id="store-keyboard-help" className="management-hint">점포를 선택한 뒤 Enter 또는 Space 키로 열 수 있습니다.</p>
      </EntryCard>}
      <EntryCard heading="내 점포" icon="store" tools={ready && <span className="management-count">총 {stores.length}곳</span>}>
        {pending && <StatusMessage kind="loading">점포 목록을 불러오는 중입니다.</StatusMessage>}
        <FormError error={error} />
        {error && <Button secondary onClick={() => setReloadKey(value => value + 1)}>다시 불러오기</Button>}
        {ready && !stores.length && <StatusMessage kind="empty">등록된 점포가 없습니다.</StatusMessage>}
        {ready && stores.length > 0 && <>
          {webglAvailable === false && <StatusMessage warning>3D 표시를 사용할 수 없습니다. 아래 점포 카드에서 계속 진행할 수 있습니다.</StatusMessage>}
          <div className="store-choices">
            {stores.map(store => <StoreCard key={store.id} store={store} selected={focusedStoreId === String(store.id)}
              pending={selectingStoreId === String(store.id)} locked={Boolean(selectingStoreId)}
              onSelect={() => focusStore(store.id)} onOpen={() => { void openStore(store.id) }} />)}
          </div>
          <div className="management-actions">
            <span className="min-w-0 flex-1 text-sm" role="status">{focusedStore ? `${focusedStore.name} 선택됨` : '열 점포를 선택해 주세요.'}</span>
            <Button disabled={!focusedStore || Boolean(selectingStoreId)} onClick={() => void openStore(focusedStore.id)}>
              {selectingStoreId ? '설정 확인 중…' : '선택 점포 열기'}
            </Button>
          </div>
        </>}
      </EntryCard>
    </div>
  </section>
}
