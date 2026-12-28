import { t } from '../../i18n/index.js'
import { ApiError } from '../../api/ApiError.js'

export const itemKinds = ['RETAIL', 'INGREDIENT']
export const baseUnits = ['EA', 'G', 'ML']

const maxLong = 9_223_372_036_854_775_807n

/** 등록 폼은 빈 문자열로, 수정 폼은 상세 조회에서 받은 값으로 초기화한다. */
export function itemFormValues(item) {
    return {
        name: item?.name ?? '',
        itemKind: item?.itemKind ?? '',
        baseUnit: item?.baseUnit ?? '',
        defaultSaleUnitPrice: numericInput(item?.defaultSaleUnitPrice),
        shortageThreshold: numericInput(item?.shortageThreshold),
        overstockThreshold: numericInput(item?.overstockThreshold),
    }
}

/** 품목 폼을 검증하고 숫자 필드를 직렬화하기 전의 값으로 반환한다. */
export function validateItemForm(values) {
    const errors = []
    const name = values.name.trim()

    if (!name || name.length > 150) {
        errors.push({ field: 'name', message: t("itemform.enterAnItemNameOf1To150Characters"), messageKey: "itemform.enterAnItemNameOf1To150Characters" })
    }
    if (!itemKinds.includes(values.itemKind)) {
        errors.push({ field: 'itemKind', message: t("itemform.selectAnItemType"), messageKey: "itemform.selectAnItemType" })
    }
    if (!baseUnits.includes(values.baseUnit)) {
        errors.push({ field: 'baseUnit', message: t("itemform.selectABaseUnit"), messageKey: "itemform.selectABaseUnit" })
    }

    const defaultSaleUnitPrice = readQuantity(values.defaultSaleUnitPrice, 'defaultSaleUnitPrice', errors)
    const shortageThreshold = readQuantity(values.shortageThreshold, 'shortageThreshold', errors)
    const overstockThreshold = readQuantity(values.overstockThreshold, 'overstockThreshold', errors)

    // 두 임계값이 모두 유효하게 입력된 경우에만 순서를 비교한다.
    if (shortageThreshold !== null && overstockThreshold !== null
        && BigInt(shortageThreshold) > BigInt(overstockThreshold)) {
        errors.push({ field: 'shortageThreshold', message: t("itemform.theLowThresholdMustNotExceedTheExcessThreshold"), messageKey: "itemform.theLowThresholdMustNotExceedTheExcessThreshold" })
    }

    requireValidFields(errors)
    return {
        name,
        itemKind: values.itemKind,
        baseUnit: values.baseUnit,
        defaultSaleUnitPrice,
        shortageThreshold,
        overstockThreshold,
    }
}

/** 초기 수량은 필수이고 0도 유효하다. */
export function validateInitialStock(value) {
    const errors = []
    const quantity = readQuantity(value, 'quantity', errors, true)

    requireValidFields(errors)
    return quantity
}

/** 표시용 빈 값과 실제 수량 0을 구분한다. */
function numericInput(value) {
    if (typeof value === 'number' && !Number.isSafeInteger(value)) {
        throw new Error(t("itemform.unableToReadServerQuantityOrAmountPrecisely"))
    }
    return value == null ? '' : String(value)
}

/** 정수 범위를 검사한 뒤 직렬화 전까지 정확한 십진 문자열로 유지한다. */
function readQuantity(value, field, errors, required = false) {
    const text = value.trim()
    if (!text) {
        if (required) errors.push({ field, message: t("itemform.enterAQuantity"), messageKey: "itemform.enterAQuantity" })
        return null
    }
    if (!/^[0-9]+$/.test(text) || BigInt(text) > maxLong) {
        errors.push({ field, message: t("stocktakeform.enterANonnegative64BitInteger"), messageKey: "stocktakeform.enterANonnegative64BitInteger" })
        return null
    }
    return BigInt(text).toString()
}

/** 기존 폼 컴포넌트가 필드 이름으로 오류를 표시할 수 있게 한다. */
function requireValidFields(errors) {
    if (errors.length) {
        throw new ApiError(400, {
            code: 'VALIDATION_FAILED',
            message: t("inventoryentry.pleaseCheckTheInputValues"), messageKey: "inventoryentry.pleaseCheckTheInputValues",
            errors,
        })
    }
}