import { t } from '../../i18n/index.js'
import { ApiError } from '../../api/ApiError.js'

const maxLong = 9_223_372_036_854_775_807n

/** 실사 수량은 빈 값 없이 0 이상의 64비트 정수만 허용한다. */
export function validateStocktakeQuantity(value) {
    const text = typeof value === 'string' ? value.trim() : ''
    const errors = []

    if (!text) {
        errors.push({ field: 'countedQuantity', message: t("stocktakeform.enterThePhysicalCount"), messageKey: "stocktakeform.enterThePhysicalCount" })
    } else if (!/^\d+$/.test(text) || BigInt(text) > maxLong) {
        errors.push({ field: 'countedQuantity', message: t("stocktakeform.enterANonnegative64BitInteger"), messageKey: "stocktakeform.enterANonnegative64BitInteger" })
    }

    if (errors.length) {
        throw new ApiError(400, {
            code: 'VALIDATION_FAILED',
            message: t("inventoryentry.pleaseCheckTheInputValues"), messageKey: "inventoryentry.pleaseCheckTheInputValues",
            errors,
        })
    }

    return BigInt(text).toString()
}
