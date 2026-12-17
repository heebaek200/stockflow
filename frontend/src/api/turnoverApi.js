import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { parseTurnoverJson } from './turnoverJson.js'

const path = (storeId, itemId, suffix) => `/api/stores/${encodeURIComponent(storeId)}/items/${encodeURIComponent(itemId)}/${suffix}`
function send(url, options = {}) {
  return requestWithSession(
    (accessToken, signal) => request(url, { ...options, signal, accessToken, parseJson: parseTurnoverJson }),
    { signal: options.signal },
  )
}
export const getTurnover = (storeId, itemId, range, { signal } = {}) => send(`${path(storeId, itemId, 'turnover')}?${new URLSearchParams(range)}`, { signal })
export const getTurnoverSettings = (storeId, itemId, { signal } = {}) => send(path(storeId, itemId, 'turnover-settings'), { signal })
export const saveTurnoverSettings = (storeId, itemId, body) => send(path(storeId, itemId, 'turnover-settings'), { method: 'PUT', body })
