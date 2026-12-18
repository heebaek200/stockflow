import { useState } from 'react'

/** 폼 제출이나 버튼 동작 한 건의 요청 진행 상태와 오류를 관리한다. */
export function useRequestState() {
  const [pending, setPending] = useState(false)
  const [error, setError] = useState()

  /** 확인창을 열기 전 동기 검증은 요청 중 표시 없이 같은 필드 오류 영역에 연결한다. */
  function validate(check) {
    setError(undefined)
    try {
      return check()
    } catch (failure) {
      setError(failure)
      return undefined
    }
  }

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

  return { pending, error, run, validate, clearError: () => setError(undefined) }
}
