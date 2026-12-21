import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { parseInventoryJson } from './inventoryJson.js'
import { DEFAULT_PAGE_SIZE } from '../utils/pagination.js'

/** 선택한 결제 수단으로 서버에 결제 준비를 요청한다. 재시도에도 같은 키를 사용한다. */
export function preparePayment(provider, requestKey) {
  return requestWithSession(accessToken => request('/api/payments', {
    method: 'POST',
    body: { provider },
    accessToken,
    headers: { 'Idempotency-Key': requestKey },
  }))
}

/** PG 반환 결과에 맞춰 결제 상태를 확인하거나 승인 전 취소·실패를 기록한다. */
export function confirmPaymentResult(paymentId, action) {
  return requestWithSession(accessToken => request(
    `/api/payments/${encodeURIComponent(paymentId)}/${encodeURIComponent(action)}`,
    { method: 'POST', accessToken },
  ))
}

/** 점주의 결제 목록을 조회한다. */
export function getPayments({ page = 0, size = DEFAULT_PAGE_SIZE, signal } = {}) {
  const query = new URLSearchParams({ page: String(page), size: String(size) })
  return requestWithSession((accessToken, requestSignal) => request(`/api/payments?${query}`, {
    accessToken, signal: requestSignal, parseJson: parseInventoryJson,
  }), { signal })
}

/** 점주의 결제 상세를 조회한다. */
export function getPayment(paymentId, { signal } = {}) {
  return requestWithSession((accessToken, requestSignal) => request(
    `/api/payments/${encodeURIComponent(paymentId)}`,
    { accessToken, signal: requestSignal },
  ), { signal })
}

/** 같은 환불 요청 키를 사용해 해당 결제의 전액 환불을 요청하거나 결과를 재확인한다. */
export function refundPayment(paymentId, requestKey) {
  return requestWithSession(accessToken => request(
    `/api/payments/${encodeURIComponent(paymentId)}/refunds`,
    {
      method: 'POST',
      accessToken,
      headers: { 'Idempotency-Key': requestKey },
    },
  ))
}

/** 현재 이용권 상태와 최종 만료 시각을 조회한다. */
export function getCurrentEntitlement({ signal } = {}) {
  return requestWithSession((accessToken, requestSignal) => request('/api/entitlements/current', { accessToken, signal: requestSignal }), { signal })
}
