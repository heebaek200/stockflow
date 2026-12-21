import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { inventoryJsonInteger, parseInventoryJson } from './inventoryJson.js'
import { DEFAULT_PAGE_SIZE, fetchAllPages } from '../utils/pagination.js'

/** 공통 인증과 정수 정밀도 보존 처리를 재사용한다. */
function send(path, options = {}) {
  return requestWithSession(
    (accessToken, signal) => request(path, { ...options, signal, accessToken, parseJson: parseInventoryJson }),
    { signal: options.signal },
  )
}
const suppliersPath = id => `/api/suppliers${id == null ? '' : `/${encodeURIComponent(id)}`}`
const ordersPath = (storeId, id) => `/api/stores/${encodeURIComponent(storeId)}/orders${id == null ? '' : `/${encodeURIComponent(id)}`}`
function query(values) {
  return new URLSearchParams(Object.entries(values).filter(([, value]) => value !== '' && value != null)).toString()
}
export const listSuppliers = ({ page = 0, size = DEFAULT_PAGE_SIZE, signal } = {}) => send(`${suppliersPath()}?${query({ page, size })}`, { signal })
export const getSupplier = (id, { signal } = {}) => send(suppliersPath(id), { signal })
export const createSupplier = body => send(suppliersPath(), { method: 'POST', body })
export const updateSupplier = (id, body) => send(suppliersPath(id), { method: 'PUT', body })
export const deleteSupplier = id => send(suppliersPath(id), { method: 'DELETE' })
export const listOrders = (storeId, { page = 0, size = DEFAULT_PAGE_SIZE, signal, ...filters } = {}) => send(`${ordersPath(storeId)}?${query({ page, size, ...filters })}`, { signal })
export const getOrder = (storeId, id, { signal } = {}) => send(ordersPath(storeId, id), { signal })
export const deleteOrder = (storeId, id) => send(ordersPath(storeId, id), { method: 'DELETE' })
function orderBody(body) {
  return { ...body, supplierId: inventoryJsonInteger(body.supplierId), items: body.items.map(row => ({
    itemId: inventoryJsonInteger(row.itemId), quantity: inventoryJsonInteger(row.quantity),
  })) }
}
export const createOrder = (storeId, body) => send(ordersPath(storeId), { method: 'POST', body: orderBody(body) })
export const updateOrder = (storeId, id, body) => send(ordersPath(storeId, id), { method: 'PUT', body: orderBody(body) })

/** 선택지를 첫 페이지만으로 제한하지 않고 활성 목록 전체를 읽는다. */
export function loadChoices(list, { signal } = {}) {
  return fetchAllPages(list, {}, signal)
}
