import { ApiError } from '../../api/ApiError.js'

/** 판매·출고·실사·실입고는 유효한 이용권이 있는 점주와 해당 점포의 소속 점원만 기록한다. */
export function canRecordInventory(account, storeId) {
    if (account?.role === 'OWNER') return account.ownerContext?.entitlementState === 'ACTIVE'
    return account?.role === 'STAFF' && account.entitlementActive === true
        && String(account.staffContext?.storeId ?? '') === String(storeId)
}

/** 서버에 보낼 양의 수량과 선택 금액을 정수 문자열로 정규화한다. 빈 금액은 0원으로 처리된다. */
export function deductionInput(quantity, amount) {
    const errors = []
    const valid = value => /^\d+$/.test(value) && BigInt(value) <= 9223372036854775807n
    if (!valid(quantity) || BigInt(quantity) === 0n) {
        errors.push({ field: 'quantity', message: '수량은 양의 64비트 정수로 입력해 주세요.' })
    }
    if (amount && !valid(amount)) {
        errors.push({ field: 'amount', message: '금액은 0 이상의 64비트 정수로 입력해 주세요.' })
    }
    if (errors.length) throw new ApiError(400, { code: 'VALIDATION_FAILED', message: '입력값을 확인해 주세요.', errors })
    return { quantity: BigInt(quantity).toString(), amount: amount ? BigInt(amount).toString() : null }
}
