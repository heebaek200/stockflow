import {requestWithSession} from '../auth/session.js'
import {request} from './http.js'
import {inventoryJsonInteger, parseInventoryJson} from './inventoryJson.js'
import {DEFAULT_PAGE_SIZE} from '../utils/pagination.js'

/** 한국 업무일, 품목, 페이지 조건에 맞는 실입고 이력을 조회한다. */
export function listReceipts(storeId, {page = 0, size = DEFAULT_PAGE_SIZE, fromDate, toDate, itemId, signal } = {}) {
    const query = new URLSearchParams({page: String(page), size: String(size)})

    // 선택하지 않은 조건은 생략해 서버가 해당 조건 없이 조회하도록 한다.
    if (fromDate) query.set('fromDate', fromDate)
    if (toDate) query.set('toDate', toDate)
    if (itemId) query.set('itemId', String(itemId))

    return requestReceipt(`${receiptsPath(storeId)}?${query}`, { signal })
}

/** 최초 수량과 정정·취소가 반영된 유효 수량을 입고 한 건 단위로 조회한다. */
export function getReceipt(storeId, receiptId, { signal } = {}) {
    return requestReceipt(receiptsPath(storeId, receiptId), {signal})
}

/** 폼에서 검증한 여러 품목을 한 건으로 저장하고 반영 직후의 현재고를 받는다. */
export function createReceipt(storeId, {receivedAt, items}, requestKey) {
    return requestReceipt(receiptsPath(storeId), {
        method: 'POST',
        headers: {'Idempotency-Key': requestKey},
        body: {
            receivedAt,
            // 서버가 돌려주는 items[n] 오류를 원래 입력 줄에 연결하도록 순서를 유지한다.
            items: items.map(({itemId, quantity}) => ({
                itemId: inventoryJsonInteger(itemId),
                quantity: inventoryJsonInteger(quantity),
            })),
        },
    })
}

export function checkReceiptQuantity(storeId, {items}, {signal} = {}) {
    return requestReceipt(`${receiptsPath(storeId)}/quantity-check`, {
        method: 'POST',
        signal,
        body: {
            items: items.map(({itemId, quantity}) => ({
                itemId: inventoryJsonInteger(itemId),
                quantity: inventoryJsonInteger(quantity),
            })),
        },
    })
}

/** 입고 상세 한 줄의 유효 수량을 사유와 함께 정정한다. */
export function correctReceiptLine(storeId, receiptId, lineId, {quantity, reason}) {
    return requestReceipt(`${receiptsPath(storeId, receiptId)}/lines/${encodeURIComponent(lineId)}/corrections`, {
        method: 'POST', body: {quantity: inventoryJsonInteger(quantity), reason},
    })
}

/** 입고 전체를 사유와 함께 취소한다. */
export function cancelReceipt(storeId, receiptId, {reason}) {
    return requestReceipt(`${receiptsPath(storeId, receiptId)}/cancellations`, {
        method: 'POST', body: {reason},
    })
}

/** 기존 인증과 공통 오류 처리를 사용하고 응답의 큰 정수를 보존한다. */
function requestReceipt(path, options = {}) {
    return requestWithSession(
        (accessToken, signal) => request(path, {...options, signal, accessToken, parseJson: parseInventoryJson}),
        {signal: options.signal},
    )
}

/** 점포와 입고 ID를 인코딩해 목록·상세 API 경로를 구성한다. */
function receiptsPath(storeId, receiptId) {
    const path = `/api/stores/${encodeURIComponent(storeId)}/receipts`
    return receiptId === undefined ? path : `${path}/${encodeURIComponent(receiptId)}`
}
