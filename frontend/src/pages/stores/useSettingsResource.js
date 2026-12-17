import { useEffect, useRef, useState } from 'react'
import { writeAccessMessage } from '../../api/writeAccess.js'

/** 점포·품목·업무일별로 키를 부여한 편집기의 조회와 저장 응답 수명을 관리한다. */
export function useSettingsResource(load) {
  const [data, setData] = useState()
  const [loadError, setLoadError] = useState()
  const [error, setError] = useState()
  const [pending, setPending] = useState(false)
  const [saved, setSaved] = useState(false)
  const [denied, setDenied] = useState('')
  const [retry, setRetry] = useState(0)
  const alive = useRef(false)
  const busy = useRef(false)
  useEffect(() => {
    let current = true
    alive.current = true
    setLoadError(undefined)
    load().then(value => { if (current) setData(value) }, failure => { if (current) setLoadError(failure) })
    return () => { current = false; alive.current = false }
  }, [retry])
  async function save(action) {
    if (busy.current) return
    busy.current = true
    setPending(true); setError(undefined); setSaved(false)
    try {
      const value = await action()
      if (alive.current) { setData(value); setSaved(true) }
    } catch (failure) {
      if (alive.current) { setError(failure); setDenied(writeAccessMessage(failure)) }
    } finally {
      busy.current = false
      if (alive.current) setPending(false)
    }
  }
  function change(value) { setData(value); setError(undefined); setSaved(false) }
  return { data, change, loadError, error, pending, saved, denied, save, retry: () => setRetry(value => value + 1) }
}
