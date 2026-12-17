import { getSessionSnapshot, requestWithSession } from '../auth/session.js'
import { request } from './http.js'

/** 소유 점포 필터와 페이지 조건으로 점원 목록을 조회한다. */
export function listStaff({ storeId, page = 0, size = 100, signal } = {}) {
  const query = new URLSearchParams({ page: String(page), size: String(size) })
  if (storeId) query.set('storeId', String(storeId))
  return requestWithSession((accessToken, requestSignal) => request(`/api/staff?${query}`, { accessToken, signal: requestSignal }), { signal })
}
export const updateStaffPermissions = (id, body) => requestWithSession(accessToken => request(`/api/staff/${encodeURIComponent(id)}/permissions`, { method: 'PUT', accessToken, body }))
export const revokeStaffAssignment = id => requestWithSession(accessToken => request(`/api/staff/${encodeURIComponent(id)}/assignment`, { method: 'DELETE', accessToken }))
export const restoreStaffAssignment = (id, body) => requestWithSession(accessToken => request(`/api/staff/${encodeURIComponent(id)}/assignment`, { method: 'PUT', accessToken, body }))

/** 점주 소유 점포에 계정·최초 배정·독립 권한을 함께 생성한다. */
export const createStaff = body => requestWithSession(accessToken => request('/api/staff', { method: 'POST', accessToken, body }))
/** 목록·페이지 골격을 소유한 호출 화면은 성공 뒤 onChanged에서 목록을 갱신한다. */
export const deleteStaff = id => requestWithSession(accessToken => request(`/api/staff/${encodeURIComponent(id)}`, { method: 'DELETE', accessToken }))
/** 점주가 새 비밀번호를 지정하며 임시 비밀번호 정책을 추가하지 않는다. */
export const resetStaffPassword = (id, body) => requestWithSession(accessToken => request(`/api/staff/${encodeURIComponent(id)}/password`, { method: 'PUT', accessToken, body }))
/** 비밀번호 변경을 저장하고 호출 화면의 재로그인 후처리에 종료 대상 세대를 전달한다. */
export async function changeStaffPassword(body) {
  const generation = getSessionSnapshot().generation
  await requestWithSession(accessToken => request('/api/staff/me/password', { method: 'PUT', accessToken, body }))
  return generation
}
