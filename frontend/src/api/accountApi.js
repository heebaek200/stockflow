import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'

/** 저장에 성공한 본인 계정 선호 언어만 화면에 적용한다. */
export function changePreferredLanguage(preferredLanguage, { signal } = {}) {
  return requestWithSession((accessToken, activeSignal) => request('/api/auth/me/preferred-language', {
    method: 'PUT', accessToken, signal: activeSignal, body: { preferredLanguage },
  }), { signal })
}

/** 공통 토큰 갱신·재시도 정책을 적용해 현재 로그인한 계정을 조회한다. */
export function getCurrentAccount({ signal } = {}) {
  return requestWithSession(
    (accessToken, requestSignal) => request('/api/auth/me', { accessToken, signal: requestSignal }),
    { signal },
  )
}
