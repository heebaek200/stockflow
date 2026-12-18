import { useEffect, useMemo, useSyncExternalStore } from 'react'
import { createTurnoverRequest } from '../stores/turnoverState.js'

/** 조건이 바뀐 렌더부터 이전 응답을 숨기고 요청 수명을 분리한다. */
export function useRecommendationRead(fetchData, dependencies) {
  const request = useMemo(() => createTurnoverRequest(fetchData), dependencies)
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  useEffect(() => { void request.load(); return request.cancel }, [request])
  return state
}
