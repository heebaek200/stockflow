import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { inventoryJsonInteger, parseInventoryJson } from './inventoryJson.js'
import { assertAllPagesAccessible, isMaxPage } from '../utils/pagination.js'

/** 공통 인증과 정수 정밀도 보존 처리를 재사용한다. */
function send(path, options = {}) {
  return requestWithSession(accessToken => request(path, { ...options, accessToken, parseJson: parseInventoryJson }))
}
const suppliersPath = id => `/api/suppliers${id == null ? '' : `/${encodeURIComponent(id)}`}`
const ordersPath = (storeId, id) => `/api/stores/${encodeURIComponent(storeId)}/orders${id == null ? '' : `/${encodeURIComponent(id)}`}`
function query(values) {
  return new URLSearchParams(Object.entries(values).filter(([, value]) => value !== '' && value != null)).toString()
}
export const listSuppliers = ({ page = 0, size = 20 } = {}) => send(`${suppliersPath()}?${query({ page, size })}`)
export const getSupplier = id => send(suppliersPath(id))
export const createSupplier = body => send(suppliersPath(), { method: 'POST', body })
export const updateSupplier = (id, body) => send(suppliersPath(id), { method: 'PUT', body })
export const deleteSupplier = id => send(suppliersPath(id), { method: 'DELETE' })
export const listOrders = (storeId, { page = 0, size = 20, ...filters } = {}) => send(`${ordersPath(storeId)}?${query({ page, size, ...filters })}`)
export const getOrder = (storeId, id) => send(ordersPath(storeId, id))
export const deleteOrder = (storeId, id) => send(ordersPath(storeId, id), { method: 'DELETE' })
function orderBody(body) {
  return { ...body, supplierId: inventoryJsonInteger(body.supplierId), items: body.items.map(row => ({
    itemId: inventoryJsonInteger(row.itemId), quantity: inventoryJsonInteger(row.quantity),
  })) }
}
export const createOrder = (storeId, body) => send(ordersPath(storeId), { method: 'POST', body: orderBody(body) })
export const updateOrder = (storeId, id, body) => send(ordersPath(storeId, id), { method: 'PUT', body: orderBody(body) })

/** 선택지를 첫 페이지만으로 제한하지 않고 활성 목록 전체를 읽는다. */
export async function loadChoices(list) {
  const items = []
  for (let page = 0; ; page += 1) {
    const result = await list({ page, size: 100 })
    assertAllPagesAccessible(result.totalElements, result.size ?? 100)
    items.push(...result.items)
    if (isMaxPage(page) || BigInt((page + 1) * 100) >= BigInt(result.totalElements) || !result.items.length) return items
  }
}
