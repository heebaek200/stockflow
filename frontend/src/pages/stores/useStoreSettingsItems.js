import { useCallback, useEffect, useMemo, useRef, useSyncExternalStore } from 'react'
import { listItems } from '../../api/inventoryApi.js'
import { loadChoices } from '../../api/purchaseApi.js'
import { createTurnoverRequest } from './turnoverState.js'

/** 설정 화면의 활성 품목을 한 번 읽고 두 편집기에 같은 조회 상태를 제공한다. */
export function useStoreSettingsItems(storeId, enabled) {
  const request = useMemo(() => createTurnoverRequest(() => enabled
    ? loadChoices(query => listItems(storeId, query)) : Promise.resolve([])), [storeId, enabled])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  const missing = useRef(new Set())
  useEffect(() => {
    missing.current = new Set()
    void request.load()
    return request.cancel
  }, [request])
  const retry = useCallback(() => { missing.current.clear(); return request.load() }, [request])
  const refreshMissing = useCallback(itemId => {
    // 동일 품목의 두 편집기가 함께 404를 받아도 목록을 한 번만 갱신한다.
    if (missing.current.has(String(itemId))) return
    missing.current.add(String(itemId))
    return request.load()
  }, [request])
  return { ...state, loadError: state.error, retry, refreshMissing }
}
