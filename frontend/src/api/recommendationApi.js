import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { inventoryJsonInteger } from './inventoryJson.js'
import { parseTurnoverJson } from './turnoverJson.js'

function read(storeId, suffix, filters = {}, signal) {
  const query = new URLSearchParams(Object.entries(filters).filter(([, value]) => value !== '' && value !== undefined))
  return requestWithSession((accessToken, requestSignal) => request(`/api/stores/${encodeURIComponent(storeId)}${suffix}${query.size ? `?${query}` : ''}`, {
    accessToken, signal: requestSignal, parseJson: parseTurnoverJson,
  }), { signal })
}

export const listRecommendations = (storeId, filters, signal) => read(storeId, '/recommendations', filters, signal)
export const getRecommendation = (storeId, id, signal) => read(storeId, `/recommendations/${encodeURIComponent(id)}`, {}, signal)
export const getOrderTrend = (storeId, itemId, filters, signal) => read(storeId, `/items/${encodeURIComponent(itemId)}/order-trend`, filters, signal)

/** 정수 식별자를 정확히 보내고 응답의 정수·소수 토큰을 원문 그대로 보존한다. */
export function requestRecommendation(storeId, { itemId, expectedReceiptOn }) {
  return requestWithSession(accessToken => request(`/api/stores/${encodeURIComponent(storeId)}/recommendations`, {
    method: 'POST', accessToken, parseJson: parseTurnoverJson,
    body: { itemId: inventoryJsonInteger(itemId), expectedReceiptOn },
  }))
}
