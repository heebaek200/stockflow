import { t } from '../i18n/index.js'
import { requestWithSession } from '../auth/session.js'
import { ApiError } from './ApiError.js'
import { request } from './http.js'
import { parseInventoryJson } from './inventoryJson.js'
import { DEFAULT_PAGE_SIZE, pageInfo } from '../utils/pagination.js'

function requestNotifications(path, method = 'GET', { signal } = {}) {
    return requestWithSession(accessToken => request(`/api/notifications${path}`, {
        accessToken, method, parseJson: parseInventoryJson, signal,
    }), { signal })
}

function integer(value, min = 0n, max = 9223372036854775807n) {
    if (typeof value === 'number' && !Number.isSafeInteger(value)) return false
    if (typeof value !== 'number' && (typeof value !== 'string' || !/^(?:0|[1-9]\d{0,18})$/.test(value))) return false
    const number = BigInt(value)
    return number >= min && number <= max
}

function timestamp(value) {
    return typeof value === 'string' && Number.isFinite(Date.parse(value))
}

function validItem(item) {
    return item && integer(item.id, 1n) && typeof item.type === 'string'
        && (item.storeId === null || integer(item.storeId, 1n))
        && (item.itemId === null || integer(item.itemId, 1n))
        && timestamp(item.notifiedAt) && (item.readAt === null || timestamp(item.readAt))
}

function validRead(data) {
    if (!integer(data?.unreadCount)) throw new ApiError(200, { message: t("notificationapi.unableToVerifyTheNotificationResponse"), messageKey: "notificationapi.unableToVerifyTheNotificationResponse" })
    return data
}

/** 조회 결과와 API의 페이지 상한을 기준으로 다음 알림 페이지가 있는지 확인한다. */
export function hasNextNotificationPage(data) {
    return Boolean(data && pageInfo(data).hasNext)
}

/** 알림 한 페이지와 전체 미열람 건수를 조회한다. */
export async function listNotifications({ page = 0, size = DEFAULT_PAGE_SIZE, signal } = {}) {
    const query = new URLSearchParams({ page: String(page), size: String(size) })
    const data = validRead(await requestNotifications(`?${query}`, 'GET', { signal }))
    if (!integer(data.page) || BigInt(data.page) !== BigInt(page) || !integer(data.size, 1n, 100n)
        || BigInt(data.size) !== BigInt(size) || !integer(data.totalElements)
        || !Array.isArray(data.items) || !data.items.every(validItem)) {
        throw new ApiError(200, { message: t("notificationapi.unableToVerifyTheNotificationListResponse"), messageKey: "notificationapi.unableToVerifyTheNotificationListResponse" })
    }
    return data
}

/** 알림 한 건을 읽음 처리하고 남은 전체 미열람 건수를 반환한다. */
export async function markNotificationRead(notificationId) {
    if (!integer(notificationId, 1n)) throw new ApiError(400, { message: t("notificationapi.unableToVerifyTheNotification"), messageKey: "notificationapi.unableToVerifyTheNotification" })
    return validRead(await requestNotifications(`/${encodeURIComponent(notificationId)}/read`, 'PATCH'))
}

/** 모든 페이지의 미열람 알림을 읽음 처리한다. */
export async function markAllNotificationsRead() {
    return validRead(await requestNotifications('/read-all', 'PATCH'))
}
