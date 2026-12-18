export const REFUND_ATTEMPT_PREFIX = 'stockflow.billing.refund.'

export function refundAttemptStorageKey(accountId, paymentId) {
    return `${REFUND_ATTEMPT_PREFIX}${accountId}.${paymentId}`
}

function refundAttemptLockName(accountId, paymentId) {
    return `stockflow.billing.refund.${accountId}.${paymentId}`
}

/** 같은 계정·결제의 환불 요청 키 저장 작업을 탭 간에 직렬화한다. */
function withRefundAttemptLock(accountId, paymentId, operation) {
    return navigator.locks.request(refundAttemptLockName(accountId, paymentId), operation)
}

/** 브라우저 탭 종료 후에도 계정·결제별 환불 요청 키와 복구 단계를 읽는다. */
export function readRefundAttempt(accountId, paymentId) {
    const saved = localStorage.getItem(refundAttemptStorageKey(accountId, paymentId))
    if (!saved) return null

    try {
        const attempt = JSON.parse(saved)
        if (attempt && typeof attempt.requestKey === 'string') {
            return {
                requestKey: attempt.requestKey,
                mode: attempt.mode === 'retry' ? 'retry' : 'recheck',
            }
        }
    } catch {
        // 기존에 문자열만 저장한 키도 미확정 가능성이 있으므로 재확인 키로 유지한다.
    }

    return { requestKey: saved, mode: 'recheck' }
}

/** 잠금 대기 중 화면을 떠났으면 키를 만들지 않는다. 기존 미확정 키를 우선한다. */
export function readRefundRequestKey(accountId, paymentId, signal) {
    return withRefundAttemptLock(accountId, paymentId, () => {
        if (signal?.aborted) return null
        const saved = readRefundAttempt(accountId, paymentId)
        if (saved) return saved.requestKey

        const attempt = { requestKey: crypto.randomUUID(), mode: 'recheck' }
        localStorage.setItem(refundAttemptStorageKey(accountId, paymentId), JSON.stringify(attempt))
        return attempt.requestKey
    })
}

/** 재확인 동작에서는 새 시도를 만들지 않고 잠금 안에서 기존 키만 읽는다. */
export function readExistingRefundRequestKey(accountId, paymentId) {
    return withRefundAttemptLock(accountId, paymentId, () => {
        return readRefundAttempt(accountId, paymentId)?.requestKey ?? null
    })
}

/** 요청에 사용한 키가 아직 현재 키일 때만 재확인·재시도 단계를 저장한다. */
export function saveRefundAttemptMode(accountId, paymentId, requestKey, mode) {
    return withRefundAttemptLock(accountId, paymentId, () => {
        const attempt = readRefundAttempt(accountId, paymentId)
        if (!attempt || attempt.requestKey !== requestKey) return false

        localStorage.setItem(
            refundAttemptStorageKey(accountId, paymentId),
            JSON.stringify({ ...attempt, mode }),
        )
        return true
    })
}

/** 요청에 사용한 키가 현재 저장된 키와 같을 때만 확정된 시도를 정리한다. */
export function clearRefundRequestKey(accountId, paymentId, requestKey) {
    return withRefundAttemptLock(accountId, paymentId, () => {
        const attempt = readRefundAttempt(accountId, paymentId)
        if (!attempt || attempt.requestKey !== requestKey) return false

        localStorage.removeItem(refundAttemptStorageKey(accountId, paymentId))
        return true
    })
}

/** 기존 환불 키가 있으면 서버 자격과 별도로 동일 시도 복구 버튼을 노출한다. */
export function hasRefundRequestKey(accountId, paymentId) {
    return Boolean(readRefundAttempt(accountId, paymentId)?.requestKey)
}
