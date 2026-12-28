import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { inventoryJsonInteger } from './inventoryJson.js'
import { parseTurnoverJson } from './turnoverJson.js'
import { DEFAULT_PAGE_SIZE } from '../utils/pagination.js'
import { currentLanguage } from '../i18n/index.js'

/** 추천 조회에서도 서버가 계산한 정수와 소수 원문을 보존한다. */
function read(storeId, path, signal) {
  return requestWithSession((accessToken, activeSignal) => request(`/api/stores/${encodeURIComponent(storeId)}/${path}`, {
    accessToken, signal: activeSignal, parseJson: parseTurnoverJson,
  }), { signal })
}

/** 선택한 품목의 월별 실제 발주량을 조회한다. */
export function getOrderTrend(storeId, { itemId, fromMonth, toMonth }, signal) {
  return read(storeId, `items/${encodeURIComponent(itemId)}/order-trend?${new URLSearchParams({ fromMonth, toMonth })}`, signal)
}

/** 이력이 남은 삭제 품목까지 포함한 검색 선택지를 조회한다. */
export function listHistoryItems(storeId, { purpose, keyword, page = 0, size = DEFAULT_PAGE_SIZE }, signal) {
  const query = new URLSearchParams({ purpose, page, size })
  if (keyword) query.set('keyword', keyword)
  return read(storeId, `recommendations/items?${query}`, signal)
}

/** 입력하지 않은 검색 조건은 전송하지 않는다. */
export function listRecommendations(storeId, { page = 0, size = DEFAULT_PAGE_SIZE, itemId, fromDate, toDate }, signal) {
  const query = new URLSearchParams({ page, size, language: currentLanguage() })
  if (itemId) query.set('itemId', itemId)
  if (fromDate) query.set('fromDate', fromDate)
  if (toDate) query.set('toDate', toDate)
  return read(storeId, `recommendations?${query}`, signal)
}

/** 재산정 없이 저장된 추천 한 건을 조회한다. */
export function getRecommendation(storeId, id, signal) {
  return read(storeId, `recommendations/${encodeURIComponent(id)}?${new URLSearchParams({ language: currentLanguage() })}`, signal)
}

/** 정수 식별자를 정확히 보내고 응답의 정수·소수 토큰을 원문 그대로 보존한다. */
export function requestRecommendation(storeId, { itemId, expectedReceiptOn }) {
  return requestWithSession(accessToken => request(`/api/stores/${encodeURIComponent(storeId)}/recommendations?${new URLSearchParams({ language: currentLanguage() })}`, {
    method: 'POST', accessToken, parseJson: parseTurnoverJson,
    body: { itemId: inventoryJsonInteger(itemId), expectedReceiptOn },
  }))
}
