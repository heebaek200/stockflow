import { useCallback, useEffect, useState } from 'react'
import { routes } from '../../app/routes.js'
import { getStoreOnboarding, listStores } from '../../api/storeApi.js'
import { Button } from '../../components/ui/Button.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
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

/** 점주가 소유 점포를 선택하거나 점포 등록 화면으로 이동한다. */
export function StoresPage({ account }) {
  const [stores, setStores] = useState([])
  const [pending, setPending] = useState(true)
  const [error, setError] = useState()
  const [selectionError, setSelectionError] = useState()
  const [selectingStoreId, setSelectingStoreId] = useState()
  const [reloadKey, setReloadKey] = useState(0)
  const owner = account?.role === 'OWNER'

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

  async function selectStore(storeId) {
    if (selectingStoreId) return
    setSelectingStoreId(String(storeId))
    setSelectionError(undefined)
    try {
      const path = await resolveStoreSelectionPath(storeId, getStoreOnboarding)
      markStoreSelected(account.accountId, storeId)
      window.location.assign(path)
    } catch (failure) {
      setSelectionError(failure)
    } finally {
      setSelectingStoreId(undefined)
    }
  }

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
        {!pending && !error && stores.length === 0 && <div className="rounded-lg border border-dashed border-[#b9cabb] bg-[#f5f7f3] px-5 py-10 text-center">
          <h3 className="font-bold text-[#193c2b]">등록된 점포가 없습니다</h3><p className="mt-2 text-sm text-[#5d6f62]">점포 등록을 시작해 주세요.</p>
        </div>}
        {!pending && !error && stores.length > 0 && <div className="grid gap-3">
          {stores.map(store => <StoreCard key={store.id} store={store}
            pending={selectingStoreId === String(store.id)}
            disabled={Boolean(selectingStoreId)}
            onSelect={() => void selectStore(store.id)} />)}
        </div>}
      </div>
    </section>
  )
}
