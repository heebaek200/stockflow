import { useCallback, useEffect, useMemo, useRef, useSyncExternalStore } from 'react'
import { listItems } from '../../api/inventoryApi.js'
import { loadChoices } from '../../api/purchaseApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'

/** 설정 목록 갱신은 기존 편집기를 유지해야 하므로 지표 조회와 상태 수명을 분리한다. */
function createSettingsItemsRequest(fetchItems) {
  let missingNotices = {}
  const listeners = new Set()
  const request = createLatestRequest(fetchItems, {
    initialStatus: 'loading',
    keepPreviousDataOnRefresh: true,
    isEmpty: items => items.length === 0,
  })
  let snapshot = { ...request.getSnapshot(), missingNotices }
  const publish = () => {
    snapshot = { ...request.getSnapshot(), missingNotices }
    listeners.forEach(listener => listener())
  }
  request.subscribe(publish)
  return {
    subscribe: listener => { listeners.add(listener); return () => listeners.delete(listener) },
    getSnapshot: () => snapshot,
    cancel: request.cancel,
    reportMissing(notice) {
      if (!notice) return
      missingNotices = { ...missingNotices, [notice.section]: notice }
      publish()
    },
    load: request.load,
  }
}

/** 설정 화면의 활성 품목을 한 번 읽고 두 편집기에 같은 조회 상태를 제공한다. */
export function useStoreSettingsItems(storeId, enabled) {
  const request = useMemo(() => createSettingsItemsRequest(signal => enabled
    ? loadChoices(query => listItems(storeId, query), { signal }) : Promise.resolve([])), [storeId, enabled])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  const missing = useRef(new Set())
  useEffect(() => {
    missing.current = new Set()
    void request.load()
    return request.cancel
  }, [request])
  const retry = useCallback(() => { missing.current.clear(); return request.load() }, [request])
  const refreshMissing = useCallback((itemId, notice) => {
    // 실패 안내는 삭제 품목 편집기가 제거된 뒤에도 같은 점포의 해당 영역에 남긴다.
    request.reportMissing(notice)
    // 동일 품목의 두 편집기가 함께 404를 받아도 목록을 한 번만 갱신한다.
    if (missing.current.has(String(itemId))) return
    missing.current.add(String(itemId))
    return request.load()
  }, [request])
  return { ...state, loadError: state.error, retry, refreshMissing }
}
