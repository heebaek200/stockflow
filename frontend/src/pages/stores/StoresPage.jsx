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
import { resolveStoreSelectionPath } from './storeSelectionNavigation.js'

async function fetchStores() {
  const first = await listStores({ page: 0, size: 100 })
  let items = first.items ?? []
  const count = Math.ceil((first.totalElements ?? items.length) / first.size)
  for (let page = 1; page < count; page += 1) items = items.concat((await listStores({ page, size: first.size })).items ?? [])
  return items
}

function getStoreHref(store, account) {
  return routes.storeSelectionPath(store.id, { onboardingComplete: account.ownerContext?.onboardingComplete })
}

/** 점주가 소유 점포를 선택하거나 점포 등록 화면으로 이동한다. */
export function StoresPage({ account }) {
  const [stores, setStores] = useState([])
  const [pending, setPending] = useState(true)
  const [error, setError] = useState()
  const [selectionError, setSelectionError] = useState()
  const [reloadKey, setReloadKey] = useState(0)
  const [webglAvailable, setWebglAvailable] = useState(null)
  const [focusedStoreId, setFocusedStoreId] = useState('')
  const [selectingStoreId, setSelectingStoreId] = useState('')
  const owner = account?.role === 'OWNER'
  const sceneStores = useMemo(() => toSceneStores(stores), [stores])
  const focusedStore = stores.find(store => String(store.id) === focusedStoreId)

  const load = useCallback(async signal => {
    setPending(true); setError(undefined)
    try { const result = await fetchStores(); if (!signal.aborted) setStores(result) }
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
      const path = await resolveStoreSelectionPath(store.id, getStoreOnboarding)
      markStoreSelected(account.accountId, store.id)
      window.location.assign(path)
    } catch (failure) {
      setSelectionError(failure)
    } finally {
      setSelectingStoreId('')
    }
  }, [account, selectingStoreId, stores])

  if (!owner) return <section className="space-y-5"><h1 className="page-title">점포 관리</h1><StatusMessage error>점포 관리는 점주 계정에서 이용할 수 있습니다.</StatusMessage></section>
  return (
    <section className="space-y-7">
      <div><p className="mb-2 text-sm font-semibold tracking-wide text-[#53745d]">STOCKFLOW · STORE MANAGEMENT</p>
        <h1 className="page-title">점포 선택</h1><p className="mt-2 text-sm text-[#5d6f62]">관리할 점포를 선택하거나 새 점포를 등록해 주세요.</p></div>
      <div className="panel space-y-4" aria-labelledby="store-list-title">
        <div className="flex flex-wrap items-center justify-between gap-3"><h2 id="store-list-title" className="text-xl font-bold">내 점포</h2>
          <a className="rounded-lg border border-[#9bb9a0] px-4 py-2 text-sm font-semibold text-[#204d35]" href={routes.newStore}>점포 등록</a></div>
        {pending && <StatusMessage>점포 목록을 불러오는 중입니다.</StatusMessage>}
        <FormError error={error} />
        {error && <Button secondary onClick={() => setReloadKey(value => value + 1)}>다시 불러오기</Button>}
        <FormError error={selectionError} />
        {!pending && !error && stores.length > 0 && <div className="space-y-3">
          <h3 className="font-semibold text-[#193c2b]">3D 점포 보기</h3>
          {webglAvailable === false
            ? <StatusMessage warning>3D 표시를 사용할 수 없습니다. 아래 점포 카드에서 계속 진행할 수 있습니다.</StatusMessage>
            : <ThreeStorePicker stores={sceneStores} focusedStoreId={focusedStoreId} onSelect={openStore} onFocusStore={focusStore} onStatus={updateWebglStatus} />}
          <p id="store-keyboard-help" className="text-sm text-[#5d6f62]">
            3D 모델이나 점포 카드를 한 번 선택해 초점을 옮기세요. 3D 장면에서는 Enter 또는 Space, 아래의 열기 링크나 선택 점포 열기 버튼으로 진입할 수 있습니다.
          </p>
          <div className="flex flex-wrap items-center justify-between gap-3" aria-live="polite">
            <p className="text-sm text-[#405b48]">{focusedStore ? `${focusedStore.name} 선택됨` : '열 점포를 선택해 주세요.'}</p>
            <Button disabled={!focusedStore || Boolean(selectingStoreId)} onClick={() => void openStore(focusedStore.id)}>
              {selectingStoreId ? '설정 확인 중…' : '선택 점포 열기'}
            </Button>
          </div>
        </div>}
        {!pending && !error && stores.length === 0 && <div className="rounded-lg border border-dashed border-[#b9cabb] bg-[#f5f7f3] px-5 py-10 text-center">
          <h3 className="font-bold text-[#193c2b]">등록된 점포가 없습니다</h3><p className="mt-2 text-sm text-[#5d6f62]">점포 등록을 시작해 주세요.</p>
        </div>}
        {!pending && !error && stores.length > 0 && <div className="grid gap-3">
          {stores.map(store => <StoreCard key={store.id} store={store}
            selected={focusedStoreId === String(store.id)}
            pending={selectingStoreId === String(store.id)}
            onSelect={() => focusStore(store.id)}
            onOpen={event => { event.preventDefault(); void openStore(store.id) }}
            href={getStoreHref(store, account)} />)}
        </div>}
      </div>
    </section>
  )
}
