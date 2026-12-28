import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { inventoryJsonInteger, parseInventoryJson } from './inventoryJson.js'
import { DEFAULT_PAGE_SIZE } from '../utils/pagination.js'

/** 점포의 활성 품목 목록을 한 페이지 조회한다. */
export function listItems(storeId, { page = 0, size = DEFAULT_PAGE_SIZE, signal } = {}) {
    const query = new URLSearchParams({ page: String(page), size: String(size) })
    return requestInventory(`${itemsPath(storeId)}?${query}`, { signal })
}

/** 선택한 품목의 상세 정보를 조회한다. */
export function getItem(storeId, itemId, { signal } = {}) {
    return requestInventory(itemsPath(storeId, itemId), { signal })
}

/** 점포에 새 품목을 등록한다. */
export function createItem(storeId, body) {
    return requestInventory(itemsPath(storeId), { method: 'POST', body: itemBody(body) })
}

/** 품목 정보와 기존 알림 임계값을 함께 저장한다. */
export function updateItem(storeId, itemId, body) {
    return requestInventory(itemsPath(storeId, itemId), { method: 'PUT', body: itemBody(body) })
}

/** 품목을 논리 삭제해 활성 목록에서 제외한다. */
export function deleteItem(storeId, itemId) {
    return requestInventory(itemsPath(storeId, itemId), { method: 'DELETE' })
}

/** 선택한 품목의 현재고, 기준 단위, 버전을 조회한다. */
export function getItemStock(storeId, itemId, { signal } = {}) {
    return requestInventory(`${itemsPath(storeId, itemId)}/stock`, { signal })
}

/** 지정한 버전 이후의 변동과 조회 당시 현재고를 가져온다. */
export function listItemMovements(storeId, itemId, afterVersion = 0, { signal } = {}) {
    const query = new URLSearchParams({ afterVersion: String(afterVersion) })
    return requestInventory(`${itemsPath(storeId, itemId)}/stock/movements?${query}`, { signal })
}

/** 점포의 실사를 기록하고 저장 직후 현재고를 반환한다. */
export function createStocktake(storeId, { itemId, countedQuantity, expectedVersion }) {
    return requestInventory(`/api/stores/${encodeURIComponent(storeId)}/stocktakes`, {
        method: 'POST', body: {
            itemId: inventoryJsonInteger(itemId),
            countedQuantity: inventoryJsonInteger(countedQuantity),
            expectedVersion: inventoryJsonInteger(expectedVersion),
        },
    })
}

/** 점주의 실사 이력을 기간과 품목 조건으로 조회한다. */
export function listStocktakes(storeId, { page = 0, size = DEFAULT_PAGE_SIZE, fromDate, toDate, itemId, signal } = {}) {
    const query = new URLSearchParams({ page: String(page), size: String(size) })
    if (fromDate) query.set('fromDate', fromDate)
    if (toDate) query.set('toDate', toDate)
    if (itemId) query.set('itemId', String(itemId))
    return requestInventory(`/api/stores/${encodeURIComponent(storeId)}/stocktakes?${query}`, { signal })
}

/** 최초 재고를 저장한다. 수량 0도 요청에 포함한다. */
export function createInitialStock(storeId, itemId, quantity) {
    return requestInventory(`${itemsPath(storeId, itemId)}/initial-stock`, {
        method: 'POST', body: { quantity: inventoryJsonInteger(quantity) },
    })
}

/** 점포의 품목을 판매하고 저장 직후 현재고를 반환한다. */
export function createSale(storeId, { itemId, quantity, amount }, requestKey) {
    return requestInventory(`${deductionsPath(storeId)}/sales`, {
        method: 'POST',
        headers: requestKey ? { 'Idempotency-Key': requestKey } : {},
        body: {
            itemId: inventoryJsonInteger(itemId),
            quantity: inventoryJsonInteger(quantity),
            amount: amount === null ? null : inventoryJsonInteger(amount),
        },
    })
}

export function checkSaleQuantity(storeId, { itemId, quantity }, { signal } = {}) {
    return requestInventory(`${deductionsPath(storeId)}/sales/quantity-check`, {
        method: 'POST',
        signal,
        body: {
            itemId: inventoryJsonInteger(itemId),
            quantity: inventoryJsonInteger(quantity),
        },
    })
}

/** 점포의 소비 또는 폐기·분실 출고를 기록한다. */
export function createIssue(storeId, { itemId, quantity, loss = false }, requestKey) {
    return requestInventory(`${deductionsPath(storeId)}/issues`, {
        method: 'POST',
        headers: requestKey ? { 'Idempotency-Key': requestKey } : {},
        body: {
            itemId: inventoryJsonInteger(itemId),
            quantity: inventoryJsonInteger(quantity),
            loss,
        },
    })
}

/** 점주의 점포별 판매 이력을 필터와 페이지 조건으로 조회한다. */
export function listSales(
    storeId,
    { page = 0, size = DEFAULT_PAGE_SIZE, fromDate, toDate, itemId, signal } = {},
) {
    const query = new URLSearchParams({ page: String(page), size: String(size) })
    if (fromDate) query.set('fromDate', fromDate)
    if (toDate) query.set('toDate', toDate)
    if (itemId) query.set('itemId', String(itemId))
    return requestInventory(`${deductionsPath(storeId)}/sales?${query}`, { signal })
}

/** 점주의 판매 이력에서 선택한 판매 상세를 조회한다. */
export function getSale(storeId, saleId, { signal } = {}) {
    return requestInventory(
        `${deductionsPath(storeId)}/sales/${encodeURIComponent(saleId)}`,
        { signal },
    )
}

/** 판매 수량과 금액을 사유와 함께 정정한다. */
export function correctSale(storeId, saleId, {quantity, amount, reason}) {
    return requestInventory(`${deductionsPath(storeId)}/sales/${encodeURIComponent(saleId)}/corrections`, {
        method: 'POST', body: {
            quantity: inventoryJsonInteger(quantity),
            amount: inventoryJsonInteger(amount),
            reason,
        },
    })
}

/** 판매를 사유와 함께 취소한다. */
export function cancelSale(storeId, saleId, {reason}) {
    return requestInventory(`${deductionsPath(storeId)}/sales/${encodeURIComponent(saleId)}/cancellations`, {
        method: 'POST', body: {reason},
    })
}

/** 기존 세션 처리와 공통 오류 응답을 사용하고 품목 JSON의 정밀도를 보존한다. */
function requestInventory(path, options = {}) {
    return requestWithSession(
        (accessToken, signal) => request(path, {
            ...options,
            signal,
            accessToken,
            parseJson: parseInventoryJson,
        }),
        { signal: options.signal },
    )
}

/** 필수 nullable 키를 유지하면서 숫자 필드만 JSON 정수로 변환한다. */
function itemBody(body) {
    return {
        ...body,
        defaultSaleUnitPrice: inventoryJsonInteger(body.defaultSaleUnitPrice),
        shortageThreshold: inventoryJsonInteger(body.shortageThreshold),
        overstockThreshold: inventoryJsonInteger(body.overstockThreshold),
    }
}

/** 점포와 품목 식별자를 인코딩해 공통 경로를 구성한다. */
function itemsPath(storeId, itemId) {
    const path = `/api/stores/${encodeURIComponent(storeId)}/items`
    return itemId === undefined ? path : `${path}/${encodeURIComponent(itemId)}`
}

/** 판매·출고 API의 공통 점포 경로를 구성한다. */
function deductionsPath(storeId) {
    return `/api/stores/${encodeURIComponent(storeId)}`
}
