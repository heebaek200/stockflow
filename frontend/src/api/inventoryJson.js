import { t } from '../i18n/index.js'
/** 품목 응답의 큰 정수는 원문 그대로 보존해 ID와 재고 버전이 반올림되지 않게 한다. */
export function parseInventoryJson(text) {
    return JSON.parse(text, (_key, value, context) => {
        if (typeof value !== 'number' || !Number.isInteger(value) || Number.isSafeInteger(value)) {
            return value
        }

        // 안전 정수 범위를 넘으면 이미 반올림된 Number 대신 원래 숫자 토큰을 사용한다.
        if (!context?.source) throw new Error(t("inventoryjson.thisBrowserCannotReadLargeStockValuesPrecisely"))
        return context.source
    })
}

/** 폼에서 검증한 십진 문자열을 API 계약의 JSON 정수로 변환한다. */
export function inventoryJsonInteger(value) {
    if (value === null) return null

    const number = Number(value)
    if (Number.isSafeInteger(number)) return number

    // 안전 정수 범위를 넘는 값은 정확한 문자열이 있을 때만 JSON 정수로 보낸다.
    if (typeof value !== 'string' || typeof JSON.rawJSON !== 'function') {
        throw new Error(t("inventoryjson.thisBrowserCannotSendLargeStockValuesPrecisely"))
    }
    return JSON.rawJSON(value)
}