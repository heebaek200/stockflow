import { useState } from 'react'

/** 폼 제출이나 버튼 동작 한 건의 요청 진행 상태와 오류를 관리한다. */
export function useRequestState() {
  const [pending, setPending] = useState(false)
  const [error, setError] = useState()

  async function run(action) {
    setPending(true)
    setError(undefined)
    try {
      return await action()
    } catch (failure) {
      setError(failure)
      return undefined
    } finally {
      setPending(false)
    }
  }

  return { pending, error, run, clearError: () => setError(undefined) }
}
