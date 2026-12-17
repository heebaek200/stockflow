import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { parseInventoryJson } from './inventoryJson.js'

/** 점포 전환과 접근 상실 후 요청·응답을 차단하며 인증 재시도 직전에도 같은 경계를 검사한다. */
export function createHandoverBoard(storeId, guard, onAccessError) {
  const base = '/api/stores/' + encodeURIComponent(storeId) + '/handover-posts'
  async function call(path = '', method = 'GET', body) {
    guard()
    try {
      const data = await requestWithSession(accessToken => {
        guard()
        return request(base + path, { accessToken, method, body, parseJson: parseInventoryJson })
      })
      guard()
      return data
    } catch (error) {
      if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(error.code)
          || (error.code === 'RESOURCE_NOT_FOUND' && (path === '' || path.startsWith('?')))) {
        await onAccessError(error)
      }
      throw error
    }
  }
  return {
    list: query => call('?' + query),
    detail: id => call('/' + id),
    save: (id, body) => call(id ? '/' + id : '', id ? 'PUT' : 'POST', body),
    remove: id => call('/' + id, 'DELETE'),
    comments: (id, page) => call(`/${id}/comments?page=${page}&size=20`),
    saveComment: (id, commentId, content) => call(`/${id}/comments` + (commentId ? '/' + commentId : ''),
      commentId ? 'PUT' : 'POST', { content }),
    removeComment: (id, commentId) => call(`/${id}/comments/${commentId}`, 'DELETE'),
  }
}
