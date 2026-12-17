import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'

/** 공통 토큰 갱신·재시도 정책을 적용해 현재 로그인한 계정을 조회한다. */
export function getCurrentAccount({ signal } = {}) {
  return requestWithSession(
    (accessToken, requestSignal) => request('/api/auth/me', { accessToken, signal: requestSignal }),
    { signal },
  )
}
