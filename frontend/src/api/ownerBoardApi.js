import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { parseInventoryJson } from './inventoryJson.js'
import { DEFAULT_PAGE_SIZE } from '../utils/pagination.js'

/** 공통 세션과 응답 처리를 재사용해 게시판 API를 호출한다. */
function call(path, method = 'GET', body, { signal } = {}) {
  return requestWithSession((accessToken, requestSignal) => request('/api/owner-posts' + path, {
    accessToken, method, body, signal: requestSignal, parseJson: parseInventoryJson,
  }), { signal })
}

/** 글·댓글 조회와 변경 API 계약을 제공한다. */
export const ownerBoard = {
  list: (query, options) => call('?' + query, 'GET', undefined, options),
  detail: (id, options) => call('/' + id, 'GET', undefined, options),
  save: (id, body) => id ? call('/' + id, 'PUT', body) : call('', 'POST', body),
  remove: id => call('/' + id, 'DELETE'),
  comments: (id, page, options) => call(`/${id}/comments?page=${page}&size=${options?.size ?? DEFAULT_PAGE_SIZE}`, 'GET', undefined, options),
  saveComment(id, commentId, content) {
    const path = `/${id}/comments`
    return commentId ? call(path + '/' + commentId, 'PUT', { content }) : call(path, 'POST', { content })
  },
  removeComment: (id, commentId) => call(`/${id}/comments/${commentId}`, 'DELETE'),
}
