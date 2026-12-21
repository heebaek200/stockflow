/**
 * 최신 조회 요청의 생명주기와 상태를 관리한다.
 * 업무별 응답 변환과 빈 결과 판단은 호출부에서 제공한다.
 * load는 현재 요청의 완료 결과를 반환하며 취소되거나 교체된 요청은 반환값이 없다.
 */
export function createLatestRequest(fetchData, {
  mapData = value => value,
  isEmpty = () => false,
  initialStatus = 'idle',
  keepPreviousDataOnRefresh = false,
} = {}) {
  let generation = 0
  let controller
  let snapshot = {
    status: initialStatus,
    pending: initialStatus === 'loading',
    refreshing: false,
    data: null,
    error: null,
  }
  const listeners = new Set()
  const publish = value => {
    snapshot = value
    listeners.forEach(listener => listener())
  }

  return {
    subscribe: listener => { listeners.add(listener); return () => listeners.delete(listener) },
    getSnapshot: () => snapshot,
    setData(data) {
      const activeController = controller
      controller = undefined
      generation++
      activeController?.abort()
      const status = isEmpty(data) ? 'empty' : 'success'
      publish({ status, pending: false, refreshing: false, data, error: null })
    },
    cancel() {
      if (!controller) return
      const activeController = controller
      controller = undefined
      generation++
      activeController.abort()
      publish({
        status: 'cancelled',
        pending: false,
        refreshing: false,
        data: keepPreviousDataOnRefresh ? snapshot.data : null,
        error: null,
      })
    },
    async load(...args) {
      controller?.abort()
      const previousData = keepPreviousDataOnRefresh ? snapshot.data : null
      const refreshing = previousData !== null
      const activeController = new AbortController()
      controller = activeController
      const current = ++generation
      publish({
        status: 'loading',
        pending: !refreshing,
        refreshing,
        data: previousData,
        error: null,
      })

      try {
        const result = await fetchData(...args, activeController.signal)
        if (current !== generation || activeController.signal.aborted) return
        const data = mapData(result)
        const status = isEmpty(data) ? 'empty' : 'success'
        publish({ status, pending: false, refreshing: false, data, error: null })
        return { status, data }
      } catch (error) {
        if (current !== generation) return
        if (activeController.signal.aborted || error?.name === 'AbortError') {
          publish({ status: 'cancelled', pending: false, refreshing: false, data: previousData, error: null })
        } else {
          publish({ status: 'error', pending: false, refreshing: false, data: previousData, error })
          return { status: 'error', error }
        }
      } finally {
        if (controller === activeController) controller = undefined
      }
    },
  }
}
