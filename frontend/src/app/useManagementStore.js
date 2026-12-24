import { useCallback, useEffect, useMemo, useSyncExternalStore } from 'react'
import { getStore } from '../api/storeApi.js'
import { createLatestRequest } from '../async/createLatestRequest.js'
import { getSelectedStoreId, subscribeStoreSelection } from '../pages/stores/storeSelectionState.js'

/** 선택 점포가 바뀌어도 계정 단위 관리 화면의 데이터와 입력은 유지한다. */
export function useManagementStore(accountId, generation, requestedStoreId) {
  const subscribe = useCallback(listener => {
    if (!accountId || !requestedStoreId) return () => {}
    return subscribeStoreSelection(accountId, listener)
  }, [accountId, requestedStoreId])
  const getSnapshot = useCallback(() => {
    if (!accountId || !requestedStoreId) return null
    return getSelectedStoreId(accountId) === requestedStoreId ? requestedStoreId : null
  }, [accountId, requestedStoreId])
  const storeId = useSyncExternalStore(subscribe, getSnapshot, getSnapshot)
  const request = useMemo(() => createLatestRequest(
    signal => getStore(storeId, { signal }),
    { initialStatus: storeId ? 'loading' : 'idle' },
  ), [accountId, generation, storeId])
  const { data, pending, error } = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  useEffect(() => {
    if (!storeId) return
    void request.load()
    return request.cancel
  }, [request, storeId])

  const canRetry = (error?.status === 0 && !error.code) || error?.status >= 500
  return {
    store: data && String(data.id) === storeId ? data : undefined,
    pending,
    error,
    retry: canRetry ? request.load : undefined,
  }
}
