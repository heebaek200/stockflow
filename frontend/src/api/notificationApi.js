import { request } from './http.js'
import { requestWithSession } from '../auth/session.js'

/** 현재 점주의 헤더 알림과 전체 미열람 수를 조회한다. */
export function listNotifications({ page = 0, size = 10 } = {}) {
  const query = new URLSearchParams({ page: String(page), size: String(size) })
  return requestWithSession(accessToken => request(`/api/notifications?${query}`, { accessToken }))
}

/** 헤더 알림 하나를 읽음 처리한다. */
export function readNotification(notificationId) {
  return requestWithSession(accessToken => request(
    `/api/notifications/${encodeURIComponent(notificationId)}/read`,
    { method: 'PATCH', accessToken },
  ))
}

/** 현재 점주의 모든 미열람 헤더 알림을 읽음 처리한다. */
export function readAllNotifications() {
  return requestWithSession(accessToken => request('/api/notifications/read-all', { method: 'PATCH', accessToken }))
}
