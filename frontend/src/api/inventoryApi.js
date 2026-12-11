import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { inventoryJsonInteger, parseInventoryJson } from './inventoryJson.js'

/** 점포의 활성 품목 목록을 한 페이지 조회한다. */
export function listItems(storeId, { page = 0, size = 20 } = {}) {
    const query = new URLSearchParams({ page: String(page), size: String(size) })
    return requestInventory(`${itemsPath(storeId)}?${query}`)
}

/** 선택한 품목의 상세 정보를 조회한다. */
export function getItem(storeId, itemId) {
    return requestInventory(itemsPath(storeId, itemId))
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
export function getItemStock(storeId, itemId) {
    return requestInventory(`${itemsPath(storeId, itemId)}/stock`)
}

/** 지정한 버전 이후의 변동과 조회 당시 현재고를 가져온다. */
export function listItemMovements(storeId, itemId, afterVersion = 0) {
    const query = new URLSearchParams({ afterVersion: String(afterVersion) })
    return requestInventory(`${itemsPath(storeId, itemId)}/stock/movements?${query}`)
}

/** 최초 재고를 저장한다. 수량 0도 요청에 포함한다. */
export function createInitialStock(storeId, itemId, quantity) {
    return requestInventory(`${itemsPath(storeId, itemId)}/initial-stock`, {
        method: 'POST', body: { quantity: inventoryJsonInteger(quantity) },
    })
}

/** 기존 세션 처리와 공통 오류 응답을 사용하고 품목 JSON의 정밀도를 보존한다. */
function requestInventory(path, options = {}) {
    return requestWithSession(accessToken => request(path, { ...options, accessToken, parseJson: parseInventoryJson }))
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