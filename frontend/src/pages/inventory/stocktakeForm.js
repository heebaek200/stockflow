import { ApiError } from '../../api/ApiError.js'

const maxLong = 9_223_372_036_854_775_807n

/** 실사 수량은 빈 값 없이 0 이상의 64비트 정수만 허용한다. */
export function validateStocktakeQuantity(value) {
    const text = typeof value === 'string' ? value.trim() : ''
    const errors = []

    if (!text) {
        errors.push({ field: 'countedQuantity', message: '실물 수량을 입력해 주세요.' })
    } else if (!/^\d+$/.test(text) || BigInt(text) > maxLong) {
        errors.push({ field: 'countedQuantity', message: '0 이상인 64비트 정수를 입력해 주세요.' })
    }

    if (errors.length) {
        throw new ApiError(400, {
            code: 'VALIDATION_FAILED',
            message: '입력값을 확인해 주세요.',
            errors,
        })
    }

    return BigInt(text).toString()
}
