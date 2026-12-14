import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { parseDashboardJson } from './dashboardJson.js'

const path = (storeId, itemId, suffix) => `/api/stores/${encodeURIComponent(storeId)}/items/${encodeURIComponent(itemId)}/${suffix}`
function send(url, options = {}) {
  return requestWithSession(accessToken => request(url, { ...options, accessToken, parseJson: parseDashboardJson }))
}
export const getTurnover = (storeId, itemId, range) => send(`${path(storeId, itemId, 'turnover')}?${new URLSearchParams(range)}`)
export const getTurnoverSettings = (storeId, itemId) => send(path(storeId, itemId, 'turnover-settings'))
export const saveTurnoverSettings = (storeId, itemId, body) => send(path(storeId, itemId, 'turnover-settings'), { method: 'PUT', body })
