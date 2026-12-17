import { useEffect, useState } from 'react'

/** 현재 조건의 응답만 반영하고 삭제 후 유효 페이지로 보정한다. */
export function usePurchaseList(load, filters) {
  const [page, setPage] = useState(0)
  const [revision, setRevision] = useState(0)
  const [state, setState] = useState({ pending: true })
  useEffect(() => {
    let active = true
    const controller = new AbortController()
    const source = { load, filters, page, revision }
    setState({ source, pending: true })
    load({ ...filters, page, size: 20, signal: controller.signal }).then(result => {
      if (!active) return
      if (!result.items.length && page > 0 && BigInt(result.totalElements) <= BigInt(page * 20)) {
        setPage(Number((BigInt(result.totalElements) > 0n ? BigInt(result.totalElements) - 1n : 0n) / 20n))
        return
      }
      setState({ source, result, pending: false })
    }).catch(error => { if (active) setState({ source, error, pending: false }) })
    return () => {
      active = false
      controller.abort()
    }
  }, [load, filters, page, revision])
  const current = state.source?.load === load && state.source?.filters === filters
    && state.source?.page === page && state.source?.revision === revision
  return { ...(current ? state : { pending: true }), page, setPage, refresh: () => setRevision(value => value + 1) }
}
