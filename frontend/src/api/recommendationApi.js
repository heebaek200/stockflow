import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { inventoryJsonInteger } from './inventoryJson.js'
import { parseTurnoverJson } from './turnoverJson.js'

/** 정수 식별자를 정확히 보내고 응답의 정수·소수 토큰을 원문 그대로 보존한다. */
export function requestRecommendation(storeId, { itemId, expectedReceiptOn }) {
  return requestWithSession(accessToken => request(`/api/stores/${encodeURIComponent(storeId)}/recommendations`, {
    method: 'POST', accessToken, parseJson: parseTurnoverJson,
    body: { itemId: inventoryJsonInteger(itemId), expectedReceiptOn },
  }))
}
