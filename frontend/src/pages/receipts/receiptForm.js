import { t } from '../../i18n/index.js'
import {ApiError} from '../../api/ApiError.js'

const maxLong = 9_223_372_036_854_775_807n

/** 입고 시각과 품목별 수량을 검증하고, API에 넘길 값을 만든다. */
export function validateReceiptForm({receivedAt, items}) {
    const errors = []
    const localTime = /^(\d{4}-\d{2}-\d{2})T([01]\d|2[0-3]):[0-5]\d$/.exec(receivedAt)

    if (!localTime || !isCalendarDate(localTime[1])) {
        errors.push({field: 'receivedAt', message: t("receiptform.enterAValidReceiptTimeInKoreaTime"), messageKey: "receiptform.enterAValidReceiptTimeInKoreaTime"})
    }
    if (items.length === 0) {
        errors.push({field: 'items', message: t("receiptform.enterAtLeastOneReceiptItem"), messageKey: "receiptform.enterAtLeastOneReceiptItem"})
    }

    const selected = new Set()
    const lines = items.map(({itemId, quantity}, index) => {
        // 서버와 같은 배열 인덱스를 사용해 오류를 해당 입력 줄에 연결한다.
        const field = `items[${index}]`
        const id = positiveInteger(itemId, `${field}.itemId`, t("receiptform.pleaseSelectAnItem"), errors)
        const amount = positiveInteger(quantity, `${field}.quantity`, t("inventoryentry.enterAPositive64BitIntegerQuantity"), errors)

        if (id !== null) {
            if (selected.has(id)) {
                errors.push({field: `${field}.itemId`, message: t("receiptform.selectEachItemOnlyOnce"), messageKey: "receiptform.selectEachItemOnlyOnce"})
            }
            selected.add(id)
        }

        return {itemId: id, quantity: amount}
    })

    requireValidFields(errors)

    // 브라우저의 시간대 설정과 관계없이 입력을 한국 시간으로 해석한다.
    return {receivedAt: `${receivedAt}:00+09:00`, items: lines}
}

/** 비어 있는 조회 조건은 생략하고, 기간과 품목 조건만 검증한다. */
export function validateReceiptFilters({fromDate = '', toDate = '', itemId = ''} = {}) {
    const errors = []
    const validFrom = !fromDate || isCalendarDate(fromDate)
    const validTo = !toDate || isCalendarDate(toDate)

    if (!validFrom) errors.push({field: 'fromDate', message: t("receiptform.enterAValidStartDate"), messageKey: "receiptform.enterAValidStartDate"})
    if (!validTo) errors.push({field: 'toDate', message: t("receiptform.enterAValidEndDate"), messageKey: "receiptform.enterAValidEndDate"})

    // 두 날짜가 유효한 경우에만 YYYY-MM-DD 문자열 순서로 기간을 비교한다.
    if (validFrom && validTo && fromDate && toDate && fromDate > toDate) {
        errors.push({field: 'toDate', message: t("receiptform.theEndDateCannotBeBeforeTheStartDate"), messageKey: "receiptform.theEndDateCannotBeBeforeTheStartDate"})
    }

    const id = itemId === '' ? null : positiveInteger(itemId, 'itemId', t("receiptform.selectTheItemAgain"), errors)
    requireValidFields(errors)

    return {
        ...(fromDate && {fromDate}),
        ...(toDate && {toDate}),
        ...(id !== null && {itemId: id}),
    }
}

/** 달력에 실제로 존재하는 날짜인지 확인한다. 윤년의 2월 29일도 검사한다. */
function isCalendarDate(value) {
    if (!/^(?!0000)\d{4}-\d{2}-\d{2}$/.test(value)) return false

    const date = new Date(`${value}T00:00:00Z`)
    // Date가 2월 30일을 3월로 보정해도 원래 날짜와 다르면 거절한다.
    return Number.isFinite(date.getTime()) && date.toISOString().slice(0, 10) === value
}

/** 양의 64비트 정수를 검사하고, API로 넘길 때까지 십진 문자열로 유지한다. */
function positiveInteger(value, field, message, errors) {
    const text = typeof value === 'string' ? value.trim() : ''
    if (/^\d+$/.test(text)) {
        const number = BigInt(text)
        if (number > 0n && number <= maxLong) return number.toString()
    }

    errors.push({field, message})
    return null
}

/** 공통 폼이 필드 이름으로 검증 메시지를 표시할 수 있게 한다. */
function requireValidFields(errors) {
    if (errors.length) {
        throw new ApiError(400, {
            code: 'VALIDATION_FAILED',
            message: t("inventoryentry.pleaseCheckTheInputValues"), messageKey: "inventoryentry.pleaseCheckTheInputValues",
            errors,
        })
    }
}