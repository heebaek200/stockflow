import { useEffect, useMemo, useSyncExternalStore } from 'react'
import { createTurnoverRequest } from '../stores/turnoverState.js'

/** 점포나 조회 조건이 바뀌면 이전 결과를 즉시 분리하고 진행 중인 요청을 취소한다. */
export function useRecommendationRead(load, storeId, query) {
  const request = useMemo(() => createTurnoverRequest(signal => load(storeId, query, signal)), [load, storeId, query])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  useEffect(() => {
    void request.load()
    return request.cancel
  }, [request])
  return { ...state, retry: () => request.load() }
}
