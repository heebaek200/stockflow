import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'

/** 로그인 세션으로 점포 목록의 한 페이지를 조회한다. */
export function listStores({ page = 0, size = 100 } = {}) {
  const query = new URLSearchParams({ page: String(page), size: String(size) })
  return requestWithSession(accessToken => request(`/api/stores?${query}`, { accessToken }))
}

/** 로그인 세션으로 점포를 등록한다. */
export function createStore(body) {
  return requestWithSession(accessToken => request('/api/stores', { method: 'POST', body, accessToken }))
}

/** 로그인 세션으로 소유 점포의 기본 정보를 조회한다. */
export function getStore(storeId) {
  return requestWithSession(accessToken => request(`/api/stores/${encodeURIComponent(storeId)}`, { accessToken }))
}

/** 로그인 세션으로 점포명과 선택 상권 정보를 수정한다. */
export function updateStore(storeId, body) {
  return requestWithSession(accessToken => request(`/api/stores/${encodeURIComponent(storeId)}`, {
    method: 'PUT', body, accessToken,
  }))
}
