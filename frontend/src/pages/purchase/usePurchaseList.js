import { useEffect, useMemo, useState, useSyncExternalStore } from 'react'
import { createLatestRequest } from '../../async/createLatestRequest.js'

/** 현재 조건의 응답만 반영하고 삭제 후 유효 페이지로 보정한다. */
export function usePurchaseList(load, filters) {
  const [page, setPage] = useState(0)
  const [revision, setRevision] = useState(0)
  const request = useMemo(() => createLatestRequest(signal => load({
    ...filters,
    page,
    size: 20,
    signal,
  }), {
    initialStatus: 'loading',
    isEmpty: result => result.items.length === 0,
  }), [load, filters, page, revision])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)

  useEffect(() => {
    void request.load()
    return request.cancel
  }, [request])

  const result = state.data
  const needsPageCorrection = result && !result.items.length && page > 0
    && BigInt(result.totalElements) <= BigInt(page * 20)
  useEffect(() => {
    if (!needsPageCorrection) return
    setPage(Number((BigInt(result.totalElements) > 0n ? BigInt(result.totalElements) - 1n : 0n) / 20n))
  }, [needsPageCorrection, page, result])

  return {
    result: needsPageCorrection ? undefined : result,
    error: state.error,
    pending: state.pending || needsPageCorrection,
    page,
    setPage,
    refresh: () => setRevision(value => value + 1),
  }
}
