import { getSessionSnapshot, requestWithSession, requireReauthentication } from '../auth/session.js'
import { request } from './http.js'

/** 점주 소유 점포에 계정·최초 배정·독립 권한을 함께 생성한다. */
export const createStaff = body => requestWithSession(accessToken => request('/api/staff', { method: 'POST', accessToken, body }))
/** 목록·페이지 골격을 소유한 호출 화면은 성공 뒤 onChanged에서 목록을 갱신한다. */
export const deleteStaff = id => requestWithSession(accessToken => request(`/api/staff/${encodeURIComponent(id)}`, { method: 'DELETE', accessToken }))
/** 점주가 새 비밀번호를 지정하며 임시 비밀번호 정책을 추가하지 않는다. */
export const resetStaffPassword = (id, body) => requestWithSession(accessToken => request(`/api/staff/${encodeURIComponent(id)}/password`, { method: 'PUT', accessToken, body }))
/** 변경 성공이 확인된 로그인 세대만 모든 탭에서 종료한다. */
export async function changeStaffPassword(body) {
  const generation = getSessionSnapshot().generation
  await requestWithSession(accessToken => request('/api/staff/me/password', { method: 'PUT', accessToken, body }))
  requireReauthentication(generation)
}
