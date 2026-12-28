import { getSessionSnapshot, requestWithSession, updateAccountDisplayName } from '../auth/session.js'
import { ApiError } from './ApiError.js'
import { request } from './http.js'

/** 공통 토큰 갱신·재시도 정책을 적용해 현재 로그인한 계정을 조회한다. */
export function getCurrentAccount({ signal } = {}) {
  return requestWithSession(
    (accessToken, requestSignal) => request('/api/auth/me', { accessToken, signal: requestSignal }),
    { signal },
  )
}

/** 저장에 성공한 이름을 헤더와 내 계정이 공유하는 상태에 반영한다. */
export async function changeOwnerDisplayName(displayName) {
  const { generation } = getSessionSnapshot()
  const saved = await requestWithSession(async accessToken => {
    try {
      const result = await request('/api/auth/owners/me/display-name', {
        method: 'PUT', accessToken, body: { displayName },
      })
      if (typeof result?.displayName === 'string') return result
    } catch (error) {
      const lostResponse = error.status === 0 && !error.code
        || error.code === 'INVALID_RESPONSE' && error.status >= 200 && error.status < 300
        || [502, 504].includes(error.status)
      if (!lostResponse) throw error
    }
    throw new ApiError(0, { code: 'DISPLAY_NAME_SAVE_UNCONFIRMED' })
  })
  updateAccountDisplayName(generation, saved.displayName)
  return saved.displayName
}

/** 저장 응답이 끊겼을 때 같은 로그인에서 조회한 이름으로 화면을 갱신한다. */
export async function confirmOwnerDisplayName(generation) {
  if (getSessionSnapshot().generation !== generation) {
    throw new ApiError(0, { code: 'SESSION_CHANGED', message: '로그인 계정이 변경되었습니다.' })
  }
  const account = await getCurrentAccount()
  if (typeof account?.displayName !== 'string') {
    throw new ApiError(0, { code: 'INVALID_RESPONSE' })
  }
  updateAccountDisplayName(generation, account.displayName)
  return account.displayName
}
