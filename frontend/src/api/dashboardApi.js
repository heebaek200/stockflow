import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { parseDashboardJson } from './dashboardJson.js'

/** 월 생략 시 서버의 한국 업무 월 기준 최근 6개월을 조회한다. */
export function getDashboard(storeId, { fromMonth, toMonth, signal } = {}) {
  const query = new URLSearchParams()
  if (fromMonth) query.set('fromMonth', fromMonth)
  if (toMonth) query.set('toMonth', toMonth)
  return requestWithSession((accessToken, requestSignal) => request(`/api/stores/${encodeURIComponent(storeId)}/dashboard${query.size ? `?${query}` : ''}`, { accessToken, signal: requestSignal, parseJson: parseDashboardJson }), { signal })
}
