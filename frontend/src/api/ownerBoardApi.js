import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { parseInventoryJson } from './inventoryJson.js'

function call(path, method = 'GET', body) {
  return requestWithSession(accessToken => request('/api/owner-posts' + path, {
    accessToken, method, body, parseJson: parseInventoryJson,
  }))
}

export const ownerBoard = {
  list: query => call('?' + query),
  detail: id => call('/' + id),
  save: (id, body) => id ? call('/' + id, 'PUT', body) : call('', 'POST', body),
  remove: id => call('/' + id, 'DELETE'),
  comments: (id, page) => call(`/${id}/comments?page=${page}&size=20`),
  saveComment(id, commentId, content) {
    const path = `/${id}/comments`
    return commentId ? call(path + '/' + commentId, 'PUT', { content }) : call(path, 'POST', { content })
  },
  removeComment: (id, commentId) => call(`/${id}/comments/${commentId}`, 'DELETE'),
}
