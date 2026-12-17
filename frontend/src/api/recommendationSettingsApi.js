import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { inventoryJsonInteger, parseInventoryJson } from './inventoryJson.js'

const storePath = id => `/api/stores/${encodeURIComponent(id)}`
const itemPath = (storeId, itemId) => `${storePath(storeId)}/items/${encodeURIComponent(itemId)}/reorder-settings`
function send(path, options = {}) {
  return requestWithSession(accessToken => request(path, { ...options, accessToken, parseJson: parseInventoryJson }))
}
export const getReorderSettings = (storeId, itemId) => send(itemPath(storeId, itemId))
export const saveReorderSettings = (storeId, itemId, body) => send(itemPath(storeId, itemId), {
  method: 'PUT', body: { ...body, minimumOrderQuantity: inventoryJsonInteger(body.minimumOrderQuantity), orderMultiple: inventoryJsonInteger(body.orderMultiple) },
})
export const getSeasons = storeId => send(`${storePath(storeId)}/settings/seasons`)
export const saveSeasons = (storeId, seasons) => send(`${storePath(storeId)}/settings/seasons`, { method: 'PUT', body: { seasons } })
export const getUsageClosure = (storeId, date) => send(`${storePath(storeId)}/usage-days/${encodeURIComponent(date)}/closure`)
export const saveUsageClosure = (storeId, date, closed) => send(`${storePath(storeId)}/usage-days/${encodeURIComponent(date)}/closure`, { method: 'PUT', body: { closed } })
