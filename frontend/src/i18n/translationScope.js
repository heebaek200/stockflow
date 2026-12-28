/** 완료 캐시·진행 요청은 한 계정·점포·언어 세대 안에서만 생존한다. */
export function createTranslationScope({ language, request, read, lookupItem, interval, maxPolls }) {
  const states = new Map(), targets = new Map(), listeners = new Set(), queued = new Set(), timers = new Set()
  const controller = new AbortController()
  const reads = new Map()
  const itemSources = new Map()
  let version = 0, scheduled = false, denied = false
  const notify = () => { version++; listeners.forEach(listener => listener()) }
  const keyOf = target => JSON.stringify([target.resourceType, String(target.resourceId), String(target.sourceVersion), target.fields[0], target.storeId && String(target.storeId), target.postId && String(target.postId)])
  const allowed = new Set(['PENDING', 'PROCESSING', 'COMPLETED', 'FAILED', 'UNAVAILABLE'])
  function accept(key, value, polls = 0) {
    if (controller.signal.aborted || denied) return
    if (states.get(key)?.status === 'COMPLETED' || states.get(key)?.denied) return
    const target = targets.get(key)
    const matches = value && value.resourceType === target.resourceType && String(value.resourceId) === String(target.resourceId)
      && String(value.sourceVersion) === String(target.sourceVersion) && value.field === target.fields[0] && value.targetLanguage === language && allowed.has(value.status)
    if (!matches || (value.status === 'COMPLETED' && (typeof value.translatedText !== 'string' || !value.translatedText.trim()))) {
      states.set(key, { status: 'UNAVAILABLE', reasonCode: 'INVALID_RESPONSE' }); notify(); return
    }
    states.set(key, value); notify()
    if (['PENDING', 'PROCESSING'].includes(value.status) && value.translationId && Number.isInteger(interval) && interval > 0 && Number.isInteger(maxPolls) && maxPolls > polls) {
      const timer = setTimeout(() => { timers.delete(timer); void check(key, polls + 1) }, interval)
      timers.add(timer)
    }
  }
  function failure(key, error) {
    if (controller.signal.aborted) return
    if ([401, 403, 404].includes(error?.status)) {
      if (error.status !== 404) { denied = true; itemSources.clear() }
      const target = targets.get(key)
      for (const [entry, candidate] of targets) {
        const same = candidate.resourceType === target.resourceType && String(candidate.resourceId) === String(target.resourceId)
        const child = target.resourceType.endsWith('_POST') && candidate.resourceType === target.resourceType.replace('_POST', '_COMMENT') && String(candidate.postId) === String(target.resourceId)
        if (error.status !== 404 || same || child) states.set(entry, { status: 'UNAVAILABLE', denied: true })
      }
      notify(); return
    }
    states.set(key, { status: 'UNAVAILABLE', reasonCode: 'PROVIDER_UNAVAILABLE', denied: [401, 403, 404].includes(error?.status) }); notify()
  }
  async function check(key, polls = 0) {
    const state = states.get(key)
    if (!state?.translationId || state.status === 'COMPLETED' || controller.signal.aborted) return
    const sequence = (reads.get(key) ?? 0) + 1; reads.set(key, sequence)
    try { const value = await read(state.translationId, { signal: controller.signal }); if (reads.get(key) === sequence) accept(key, value, polls) }
    catch (error) { if (reads.get(key) === sequence) failure(key, error) }
  }
  async function flush() {
    scheduled = false
    const keys = [...queued]; queued.clear()
    if (!keys.length || controller.signal.aborted) return
    try {
      const result = await request(language, keys.map(key => targets.get(key)), { signal: controller.signal })
      if (controller.signal.aborted) return
      for (const key of keys) {
        const target = targets.get(key)
        const matches = result?.items?.filter(item => item.resourceType === target.resourceType && String(item.resourceId) === String(target.resourceId)
          && item.field === target.fields[0] && String(item.sourceVersion) === String(target.sourceVersion)) ?? []
        accept(key, matches.length === 1 ? matches[0] : null)
      }
    } catch (error) { keys.forEach(key => failure(key, error)) }
  }
  return {
    keyOf, get: key => states.get(key) ?? (denied ? { status: 'UNAVAILABLE', denied: true } : undefined), getSnapshot: () => version,
    isDenied: () => denied,
    subscribe(listener) { listeners.add(listener); return () => listeners.delete(listener) },
    ensure(target, retry = false) {
      const key = keyOf(target)
      if (language === 'ko' || denied || controller.signal.aborted || states.get(key)?.status === 'COMPLETED' || (!retry && states.has(key))) return key
      targets.set(key, target); states.set(key, { status: 'PENDING' }); queued.add(key); notify()
      if (!scheduled) { scheduled = true; queueMicrotask(flush) }
      return key
    },
    check,
    checkAll() { for (const key of states.keys()) void check(key) },
    itemSource(id) {
      if (!lookupItem || denied || controller.signal.aborted) return Promise.resolve(null)
      if (!itemSources.has(String(id))) itemSources.set(String(id), lookupItem(id, { signal: controller.signal }).then(value => controller.signal.aborted ? null : value).catch(() => null))
      return itemSources.get(String(id))
    },
    dispose() { controller.abort(); timers.forEach(clearTimeout); timers.clear(); states.clear(); targets.clear(); queued.clear(); itemSources.clear(); listeners.clear() },
  }
}
