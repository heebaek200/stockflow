import { useState, useSyncExternalStore } from 'react'
import { createEmailVerification } from '../auth/emailVerification.js'

/** 이메일 확인 화면마다 독립된 메모리 상태를 만들고 새로고침 시 확인 증명을 초기화한다. */
export function useEmailVerification() {
  const [verification] = useState(createEmailVerification)
  const state = useSyncExternalStore(verification.subscribe, verification.getSnapshot)
  return { ...state, ...verification }
}
