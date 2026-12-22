import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { createPageRequest } from '../async/createPageRequest.js'
import { DEFAULT_PAGE_SIZE, pageInfo, pageNumber } from '../utils/pagination.js'

/** 조회 조건을 적용하면 첫 페이지로 이동하고 재조회 시에는 지정한 페이지를 유지한다. */
export function useListQuery(initialFilters) {
  const [query, setQuery] = useState({ page: 0, filters: initialFilters, revision: 0 })
  const setFilters = useCallback(filters => setQuery(current => ({ ...current, page: 0, filters, newest: false })), [])
  const setPage = useCallback(page => setQuery(current => ({ ...current, page: pageNumber(page), newest: false })), [])
  const refresh = useCallback((page, { newest = false } = {}) => setQuery(current => ({
    ...current, page: pageNumber(page ?? current.page), newest, revision: current.revision + 1,
  })), [])
  return {
    ...query,
    setFilters,
    setPage,
    refresh,
  }
}

/** 목록 범위가 바뀌면 이전 조회를 취소하고 현재 페이지의 데이터와 상태를 제공한다. */
export function usePageRead(load, {
  page = 0, size = DEFAULT_PAGE_SIZE, filters, newest = false, revision, enabled = true,
} = {}) {
  const request = useMemo(() => createPageRequest(load, { enabled }),
    [load, enabled, page, size, filters, newest, revision])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  const options = useMemo(() => ({ page, size, filters, newest }), [page, size, filters, newest])
  useEffect(() => {
    if (!enabled) return
    void request.load(options)
    return request.cancel
  }, [enabled, options, request])

  const result = state.data
  return {
    ...state,
    result,
    info: result && pageInfo(result),
    page: result?.page ?? page,
    size: result?.size ?? size,
    retry: () => request.load(options),
  }
}

/** 서버 페이지 조회의 조건, 이동과 갱신을 화면에 연결한다. */
export function usePagedList(load, { initialFilters, enabled = true, validate = () => true } = {}) {
  const query = useListQuery(initialFilters)
  const state = usePageRead(load, { ...query, enabled: enabled && validate(query.filters) })
  const currentPage = useRef(state.page)
  // 저장 중 사용자가 페이지를 이동했거나 서버 응답으로 페이지를 보정했을 수 있다.
  useLayoutEffect(() => { currentPage.current = state.page }, [state.page])
  return {
    ...query,
    ...state,
    refresh: (page = currentPage.current, config) => query.refresh(page, config),
  }
}
