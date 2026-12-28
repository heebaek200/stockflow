import { useEffect, useMemo, useSyncExternalStore } from 'react'
import { getStoreOnboarding } from '../../api/storeApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { Button } from '../../components/ui/Button.jsx'
import { inventorySummary } from '../items/itemDisplay.js'
import { useItemCatalog } from '../items/useItemCatalog.js'
import { storeAreaName } from './storeAreas.js'
import { remainingOnboardingSteps } from './storeSelectionNavigation.js'

// 재고 조회 실패는 정보창에 표시하고 점포 열기는 그대로 제공한다.
function ignoreCatalogError() {}

function StatusLine({ children }) {
  return <p className="text-sm" role="status">{children}</p>
}

function StockShortageStatus({ storeId }) {
  const { items, stocks, error } = useItemCatalog(storeId, ignoreCatalogError)
  const { counts } = inventorySummary(items, stocks)
  if (error || counts?.failed) return <StatusLine>재고 상태를 확인할 수 없습니다.</StatusLine>
  if (!counts || counts.pending) return <StatusLine>재고 확인 중…</StatusLine>
  if (counts.low === 0) return null
  return <StatusLine><span className="font-semibold text-danger">재고 부족 {counts.low}품목</span></StatusLine>
}

/** 계정의 첫 설정이 필요한 동안 선택 점포의 잔여 단계를 확인한다. */
function OnboardingStatus({ storeId }) {
  const request = useMemo(() => createLatestRequest(
    async signal => remainingOnboardingSteps(storeId, await getStoreOnboarding(storeId, { signal })),
    { initialStatus: 'loading' },
  ), [storeId])
  const { data: remaining, error } = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)

  useEffect(() => {
    void request.load()
    return request.cancel
  }, [request])

  if (error) return <StatusLine>첫 설정 상태를 확인할 수 없습니다.</StatusLine>
  if (remaining > 0) return <StatusLine>첫 설정 {remaining}단계 남음</StatusLine>
  if (remaining === 0) return <StockShortageStatus storeId={storeId} />
  return <StatusLine>점포 상태 확인 중…</StatusLine>
}

/** 포커스된 점포의 이름과 진입 전에 확인할 현재 상태를 표시한다. */
export function StoreFocusPanel({ store, onboardingComplete, locked, opening, onOpen }) {
  const area = storeAreaName(store.areaCode)
  return <aside aria-label="선택한 점포 정보" className="store-focus-panel">
    <div className="store-focus-copy">
      <h2 title={store.name}>{store.name}</h2>
      {area && <p className="store-focus-area" title={area}>{area}</p>}
      {onboardingComplete ? <StockShortageStatus storeId={store.id} /> : <OnboardingStatus storeId={store.id} />}
    </div>
    <Button disabled={locked} onClick={onOpen}>{opening ? '설정 확인 중…' : '점포 열기'}</Button>
  </aside>
}
