import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { inventoryJsonInteger, parseInventoryJson } from './inventoryJson.js'

const storePath = id => `/api/stores/${encodeURIComponent(id)}`
const itemPath = (storeId, itemId) => `${storePath(storeId)}/items/${encodeURIComponent(itemId)}/reorder-settings`
function send(path, options = {}) {
  const { signal } = options
  return requestWithSession(
    (accessToken, requestSignal) => request(path, { ...options, signal: requestSignal, accessToken, parseJson: parseInventoryJson }),
    { signal },
  )
}
export const getReorderSettings = (storeId, itemId, options = {}) => send(itemPath(storeId, itemId), options)
export const saveReorderSettings = (storeId, itemId, body) => send(itemPath(storeId, itemId), {
  method: 'PUT', body: { ...body, minimumOrderQuantity: inventoryJsonInteger(body.minimumOrderQuantity), orderMultiple: inventoryJsonInteger(body.orderMultiple) },
})
export const getSeasons = (storeId, options = {}) => send(`${storePath(storeId)}/settings/seasons`, options)
export const saveSeasons = (storeId, seasons) => send(`${storePath(storeId)}/settings/seasons`, { method: 'PUT', body: { seasons } })
export const getUsageClosure = (storeId, date, options = {}) => send(`${storePath(storeId)}/usage-days/${encodeURIComponent(date)}/closure`, options)
export const saveUsageClosure = (storeId, date, closed) => send(`${storePath(storeId)}/usage-days/${encodeURIComponent(date)}/closure`, { method: 'PUT', body: { closed } })
