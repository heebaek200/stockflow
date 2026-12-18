/** 추천 결과를 유지하면서 목록과 개별 품목 정보만 갱신한다. */
export function createRecommendationCatalog(loadItems, getItem) {
  let disposed = false, loading, updating
  let snapshot = { data: null, pending: false, refreshing: false, error: null, itemPending: false, itemError: null, itemId: null }
  const listeners = new Set()
  const publish = patch => { if (!disposed) { snapshot = { ...snapshot, ...patch }; listeners.forEach(listener => listener()) } }
  return {
    subscribe: listener => { listeners.add(listener); return () => listeners.delete(listener) },
    getSnapshot: () => snapshot,
    cancel() { disposed = true },
    load() {
      if (disposed) return Promise.resolve()
      if (loading) return loading
      publish({ pending: snapshot.data === null, refreshing: true, error: null })
      loading = Promise.resolve().then(loadItems).then(data => {
        if (disposed) return
        publish({ data, pending: false, refreshing: false })
        return data
      }, error => { publish({ error, pending: false, refreshing: false }) }).finally(() => { loading = null })
      return loading
    },
    refreshItem(itemId) {
      if (disposed) return Promise.resolve()
      if (updating) return updating
      publish({ itemPending: true, itemError: null, itemId })
      updating = Promise.resolve().then(() => getItem(itemId)).then(item => {
        publish({ data: snapshot.data?.map(previous => String(previous.id) === String(itemId) ? item : previous), itemPending: false })
      }, itemError => { publish({ itemError, itemPending: false }) }).finally(() => { updating = null })
      return updating
    },
  }
}
