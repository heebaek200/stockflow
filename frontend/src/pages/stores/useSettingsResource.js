import { useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { writeAccessMessage } from '../../api/writeAccess.js'

/** 점포·품목·업무일별로 키를 부여한 편집기의 조회와 저장 응답 수명을 관리한다. */
export function useSettingsResource(load, scopeKey) {
  const loadRef = useRef(load)
  loadRef.current = load
  const [retryVersion, setRetryVersion] = useState(0)
  const request = useMemo(() => createLatestRequest(
    signal => loadRef.current(signal),
    { initialStatus: 'loading', isEmpty: value => value == null },
  ), [retryVersion, scopeKey])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  const [error, setError] = useState()
  const [pending, setPending] = useState(false)
  const [saved, setSaved] = useState(false)
  const [denied, setDenied] = useState('')
  const alive = useRef(false)
  const busy = useRef(false)
  const currentScope = useRef(scopeKey)
  currentScope.current = scopeKey
  useEffect(() => {
    alive.current = true
    setError(undefined)
    setPending(false)
    setSaved(false)
    setDenied('')
    void request.load()
    return () => { alive.current = false; request.cancel() }
  }, [request])
  async function save(action, control) {
    if (busy.current) return
    if (control && !control.begin()) return
    const saveScope = scopeKey
    busy.current = true
    setPending(true); setError(undefined); setSaved(false)
    try {
      const value = await action()
      if (alive.current && Object.is(currentScope.current, saveScope)) {
        request.setData(value)
        setSaved(true)
      }
    } catch (failure) {
      if (alive.current && Object.is(currentScope.current, saveScope)) {
        setError(failure); setDenied(writeAccessMessage(failure))
        if (failure.code === 'ENTITLEMENT_REQUIRED') control?.deny(failure)
      }
    } finally {
      busy.current = false
      control?.finish()
      if (alive.current && Object.is(currentScope.current, saveScope)) setPending(false)
    }
  }
  function change(value) { request.setData(value); setError(undefined); setSaved(false) }
  return {
    status: state.status,
    data: state.data,
    change,
    loadError: state.status === 'error' ? state.error : undefined,
    refreshing: state.refreshing,
    error,
    pending,
    saved,
    denied,
    save,
    retry: () => setRetryVersion(value => value + 1),
  }
}

/** 편집기보다 상위에서 잠금과 확인된 만료 상태를 유지한다. */
export function useSettingsWriteControl(allowed, expiredInitially = false) {
  const [pending, setPending] = useState(false)
  const [expired, setExpired] = useState(expiredInitially)
  const [denialError, setDenialError] = useState()
  const busy = useRef(false)
  const denied = useRef(false)
  return {
    pending, expired, canEdit: allowed && !expired,
    isBusy: () => busy.current,
    begin() {
      if (!allowed || busy.current || denied.current) return false
      busy.current = true; setPending(true)
      return true
    },
    finish() { busy.current = false; setPending(false) },
    denialError,
    deny(error) { denied.current = true; setExpired(true); setDenialError(error) },
  }
}
