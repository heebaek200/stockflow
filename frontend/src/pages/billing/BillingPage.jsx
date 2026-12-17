import { useCallback, useEffect, useRef, useState } from 'react'
import * as PortOne from '@portone/browser-sdk/v2'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import {
    confirmPaymentResult,
    getCurrentEntitlement,
    getPayment,
    getPayments,
    preparePayment,
    refundPayment,
} from '../../api/billingApi.js'
import { routes } from '../../app/routes.js'
import {
    clearRefundRequestKey,
    hasRefundRequestKey,
    readExistingRefundRequestKey,
    readRefundAttempt,
    readRefundRequestKey,
    REFUND_ATTEMPT_PREFIX,
    refundAttemptStorageKey,
    saveRefundAttemptMode,
} from './refundAttemptStorage.js'
import { MAX_PAGE, isMaxPage } from '../../utils/pagination.js'

const PRICE = 9900
const PAGE_SIZE = 20
const PREPARE_KEY = 'stockflow.billing.prepare'
const PAYMENT_REF_PREFIX = 'stockflow.billing.payment.'

const providerNames = {
    KAKAOPAY: '카카오페이',
    TOSS_PAY: '토스페이',
}

const providerSlugs = {
    KAKAOPAY: 'kakaopay',
    TOSS_PAY: 'toss-pay',
}

const slugProviders = {
    kakaopay: 'KAKAOPAY',
    'toss-pay': 'TOSS_PAY',
}

function formatDateTime(value) {
    if (!value) return '없음'

    return new Intl.DateTimeFormat('ko-KR', {
        timeZone: 'Asia/Seoul',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
        hourCycle: 'h23',
    }).format(new Date(value))
}

function getPaymentStatus(status, failureCode) {
    if (status === 'APPROVED') return '승인 완료'
    if (status === 'PENDING') return '결과 확인 중'

    if (failureCode === 'PAYMENT_CANCELLED') return '사용자 취소'
    if (failureCode === 'PAYMENT_DECLINED') return '결제 실패'
    if (status === 'FAILED') return '실패'

    return status || '상태 확인 불가'
}

function getEntitlementState(state) {
    if (state === 'ACTIVE') return '이용 중'
    if (state === 'INACTIVE') return '만료'
    if (state === 'NOT_PURCHASED') return '구매 이력 없음'
    return '확인 중'
}

function getRefundStatus(status, attemptMode) {
    if (status === 'SUCCEEDED') return '환불 완료'
    if (status === 'FAILED') return '환불 실패'
    if (attemptMode === 'recheck') return '환불 결과 확인 필요'
    if (attemptMode === 'retry') return '다른 처리 종료 후 재시도 대기'
    return '확정된 환불 이력 없음'
}

function formatAmount(amount) {
    return `${Number(amount ?? 0).toLocaleString('ko-KR')}원`
}

function prepareStorageKey(accountId) {
    return `${PREPARE_KEY}.${accountId}`
}

function readPrepareAttempts(accountId) {
    try {
        const saved = JSON.parse(sessionStorage.getItem(prepareStorageKey(accountId)))
        return saved && typeof saved === 'object' ? saved : {}
    } catch {
        return {}
    }
}

/**
 * 계정과 결제사별 준비 요청 키를 재사용한다.
 * 결제사 전환이나 재요청으로 같은 논리 결제가 새 요청으로 바뀌지 않게 한다.
 */
function readPrepareAttempt(accountId, provider) {
    const attempts = readPrepareAttempts(accountId)
    if (attempts[provider]?.requestKey) return attempts[provider]

    const attempt = { provider, requestKey: crypto.randomUUID() }
    sessionStorage.setItem(
        prepareStorageKey(accountId),
        JSON.stringify({ ...attempts, [provider]: attempt }),
    )
    return attempt
}

function savePrepareAttempt(accountId, attempt) {
    const attempts = readPrepareAttempts(accountId)
    sessionStorage.setItem(
        prepareStorageKey(accountId),
        JSON.stringify({ ...attempts, [attempt.provider]: attempt }),
    )
}

/**
 * 서버에서 승인 또는 실패가 확정된 결제의 준비 정보만 제거한다.
 * 다른 결제사나 계정의 진행 중인 요청 키는 보존한다.
 */
function clearPrepareAttempt(paymentId, accountId) {
    const attempts = readPrepareAttempts(accountId)
    let changed = false
    for (const [provider, attempt] of Object.entries(attempts)) {
        if (String(attempt?.paymentId) === String(paymentId)) {
            delete attempts[provider]
            changed = true
        }
    }

    if (changed) {
        sessionStorage.setItem(prepareStorageKey(accountId), JSON.stringify(attempts))
    }

    sessionStorage.removeItem(`${PAYMENT_REF_PREFIX}${paymentId}`)
}

function savePaymentReference(paymentId, provider, providerPaymentId) {
    sessionStorage.setItem(
        `${PAYMENT_REF_PREFIX}${paymentId}`,
        JSON.stringify({ provider, providerPaymentId }),
    )
}

function readPaymentReference(paymentId) {
    try {
        return JSON.parse(
            sessionStorage.getItem(`${PAYMENT_REF_PREFIX}${paymentId}`),
        )
    } catch {
        return null
    }
}

/**
 * SDK 결과는 서버에 확인을 요청하는 분류값으로만 사용한다.
 * 결제 완료 여부는 항상 서버 응답으로 판단한다.
 */
function getConfirmationAction(result) {
    if (result?.code === 'USER_CANCEL') return 'checkout-cancellation'
    if (result?.code) return 'checkout-failure'
    return 'approve'
}

function getReturnQuery() {
    const params = new URLSearchParams(location.search)
    const paymentIds = params.getAll('paymentId')

    return {
        providerPaymentId:
            paymentIds.length === 1 ? paymentIds[0] : undefined,
        hasDuplicateValues: paymentIds.length > 1,
    }
}

export function BillingPage({ account, returnParams, invalidReturnPath = false, onApiError }) {
    const [provider, setProvider] = useState('KAKAOPAY')
    const [payments, setPayments] = useState([])
    const [historyLoading, setHistoryLoading] = useState(true)
    const [historyLoaded, setHistoryLoaded] = useState(false)
    const [page, setPage] = useState(0)
    const [totalElements, setTotalElements] = useState(0)
    const [currentEntitlement, setCurrentEntitlement] = useState(null)
    const [selectedPayment, setSelectedPayment] = useState(null)
    const [message, setMessage] = useState('')
    const [error, setError] = useState(null)
    const [pending, setPending] = useState(false)
    const [, setRefundAttemptRevision] = useState(0)
    const handledReturn = useRef(false)

    useEffect(() => {
        if (!account?.accountId) return undefined
        const controller = new AbortController()

        const keyPrefix = `${REFUND_ATTEMPT_PREFIX}${account.accountId}.`
        const handleRefundAttemptStorage = (event) => {
            if (!event.key?.startsWith(keyPrefix)) return

            setRefundAttemptRevision((revision) => revision + 1)
            const paymentId = selectedPayment?.paymentId
            if (paymentId && event.key === refundAttemptStorageKey(account.accountId, paymentId)) {
                void getPayment(paymentId, { signal: controller.signal })
                    .then(payment => {
                        if (controller.signal.aborted) return
                        // 조회가 끝난 시점에도 같은 결제가 선택된 경우에만 상세를 갱신한다.
                        setSelectedPayment(current =>
                            current?.paymentId === paymentId ? payment : current,
                        )
                    })
                    .catch(() => {})
            }
        }

        window.addEventListener('storage', handleRefundAttemptStorage)
        return () => {
            window.removeEventListener('storage', handleRefundAttemptStorage)
            controller.abort()
        }
    }, [account?.accountId, selectedPayment?.paymentId])

    const reportAccessError = useCallback((requestError) => {
        if (!['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(requestError?.code)) {
            return false
        }
        onApiError?.(requestError)
        return true
    }, [onApiError])

    const refreshPage = useCallback(async (targetPage = 0, { preserveFeedback = false, signal } = {}) => {
        if (!preserveFeedback) setError(null)
        setHistoryLoading(true)

        try {
            const [paymentResult, entitlementResult] = await Promise.all([
                getPayments({ page: targetPage, size: PAGE_SIZE, signal }),
                getCurrentEntitlement({ signal }),
            ])

            if (signal?.aborted) return
            setPayments(paymentResult.items ?? [])
            setPage(paymentResult.page ?? targetPage)
            setTotalElements(paymentResult.totalElements ?? 0)
            setCurrentEntitlement(entitlementResult)
            setHistoryLoaded(true)
        } catch (requestError) {
            if (signal?.aborted) return
            reportAccessError(requestError)
            throw requestError
        } finally {
            if (!signal?.aborted) setHistoryLoading(false)
        }
    }, [reportAccessError])

    useEffect(() => {
        if (account?.role !== 'OWNER' || invalidReturnPath) return
        const controller = new AbortController()
        void refreshPage(0, { signal: controller.signal }).catch(error => {
            if (!controller.signal.aborted) setError(error)
        })
        return () => controller.abort()
    }, [account?.role, invalidReturnPath, refreshPage])

    const showServerPayment = useCallback(async (paymentId) => {
        const payment = await getPayment(paymentId)
        setSelectedPayment(payment)
        await refreshPage()
        return payment
    }, [refreshPage])

    /**
     * 서버에 결제 결과를 확인하고 상세·목록·이용권을 갱신한다.
     * 결과 미확정이면 PENDING을 실패로 단정하지 않고 재확인할 수 있도록 상세와 목록을 다시 조회한다.
     */
    const confirmAndRefresh = useCallback(async (paymentId, action) => {
        setPending(true)
        setError(null)

        try {
            const payment = await confirmPaymentResult(paymentId, action)
            if (payment.status === 'APPROVED' || payment.status === 'FAILED') {
                clearPrepareAttempt(paymentId, account?.accountId)
            }
            setSelectedPayment(payment)
            setMessage(
                payment.status === 'APPROVED'
                    ? '서버에서 결제 승인을 확인했습니다.'
                    : payment.status === 'FAILED'
                        ? getPaymentStatus(payment.status, payment.failureCode)
                        : '결제 결과를 아직 확정하지 못했습니다. 같은 결제 건을 다시 확인해 주세요.',
            )
            await refreshPage()
            return payment
        } catch (requestError) {
            if (reportAccessError(requestError)) return null
            setError(requestError)
            const resultUnconfirmed = requestError.code === 'PAYMENT_RESULT_UNCONFIRMED'
            setMessage(
                resultUnconfirmed
                    ? '결제 결과를 확인 중입니다. 잠시 후 같은 결제 건을 다시 확인해 주세요.'
                    : '',
            )

            if (resultUnconfirmed) {
                try {
                    const payment = await getPayment(paymentId)
                    setSelectedPayment(payment)
                } catch {
                    // 상세 조회가 실패해도 원래의 미확정 오류와 재확인 안내를 유지한다.
                }

                try {
                    await refreshPage(0, { preserveFeedback: true })
                } catch {
                    // 목록 조회가 실패해도 원래의 미확정 오류와 재확인 안내를 유지한다.
                }
            }
            return null
        } finally {
            setPending(false)
        }
    }, [account?.accountId, refreshPage, reportAccessError])

    useEffect(() => {
        if (
            !returnParams ||
            invalidReturnPath ||
            handledReturn.current ||
            account?.role !== 'OWNER'
        ) {
            return
        }

        handledReturn.current = true
        const controller = new AbortController()

        /**
         * 반환 경로와 PG 식별자를 서버 저장 정보와 대조한 뒤 결제 결과를 확인한다.
         * URL 값만으로 성공을 표시하지 않고, 대조가 안 되면 서버 상태만 보여준다.
         */
        async function handleReturn() {
            const internalPaymentId = returnParams.paymentId
            const expectedProvider = slugProviders[returnParams.provider]

            // 문서상 반환 outcome은 result로 고정한다.
            if (
                returnParams.outcome !== 'result' ||
                !expectedProvider ||
                !/^[1-9]\d*$/.test(internalPaymentId)
            ) {
                setMessage('결제 반환 경로를 확인할 수 없습니다.')
                return
            }

            const query = getReturnQuery()
            // PG가 반환한 쿼리는 필요한 식별자를 읽은 뒤 주소창에서 제거한다.
            history.replaceState(null, '', routes.billing)

            // 소유 결제인지 서버에서 먼저 확인한다. URL의 provider는 성공 근거가 아니다.
            let payment
            try {
                payment = await getPayment(internalPaymentId, { signal: controller.signal })
            } catch (requestError) {
                if (!controller.signal.aborted) setError(requestError)
                return
            }

            if (controller.signal.aborted) return

            setSelectedPayment(payment)

            if (payment.provider !== expectedProvider) {
                setMessage('결제사 정보가 결제 내역과 일치하지 않습니다.')
                await refreshPage(0, { signal: controller.signal })
                return
            }

            const savedReference = readPaymentReference(internalPaymentId)

            if (
                query.hasDuplicateValues ||
                !query.providerPaymentId ||
                !savedReference ||
                savedReference.provider !== expectedProvider ||
                savedReference.providerPaymentId !== query.providerPaymentId
            ) {
                setMessage(
                    '결제사 반환 정보를 대조할 수 없어 서버에 저장된 상태만 표시합니다.',
                )
                await refreshPage(0, { signal: controller.signal })
                return
            }

            if (payment.status === 'PENDING') {
                // 모바일 반환의 outcome은 result로 고정이다. 쿼리 코드로
                // 취소·실패를 추측하지 않고 동일 결제를 서버에서 재확인한다.
                await confirmAndRefresh(internalPaymentId, 'approve')
            } else {
                clearPrepareAttempt(internalPaymentId, account?.accountId)
                setMessage(`서버 결제 상태: ${getPaymentStatus(payment.status, payment.failureCode)}`)
                await refreshPage(0, { signal: controller.signal })
            }

        }

        void handleReturn().catch((requestError) => {
            if (controller.signal.aborted) return
            if (!reportAccessError(requestError)) setError(requestError)
        })
        return () => controller.abort()
    }, [
        account?.accountId,
        account?.role,
        invalidReturnPath,
        returnParams,
        confirmAndRefresh,
        refreshPage,
        reportAccessError,
    ])

    /**
     * 저장된 준비 키로 서버에서 결제를 준비하고 PG 창을 연 뒤 서버에 결과를 확인한다.
     * 응답이 불확실하거나 다른 결제가 진행 중이면 실패로 새 결제를 만들지 않고 기존 결제 확인을 안내한다.
     */
    async function startPayment() {
        if (pending) return

        setPending(true)
        setError(null)
        setMessage('결제를 준비하고 있습니다.')

        try {
            const attempt = readPrepareAttempt(account.accountId, provider)
            const prepared = await preparePayment(provider, attempt.requestKey)
            savePrepareAttempt(account.accountId, {
                ...attempt,
                paymentId: String(prepared.paymentId),
            })

            if (!prepared.checkout) {
                if (prepared.status === 'APPROVED' || prepared.status === 'FAILED') {
                    clearPrepareAttempt(prepared.paymentId, account.accountId)
                }
                setMessage(
                    `기존 결제의 서버 상태: ${getPaymentStatus(prepared.status)}`,
                )
                await showServerPayment(prepared.paymentId)
                return
            }

            const providerSlug = providerSlugs[prepared.provider]
            if (!providerSlug) {
                throw new Error('문서에 정의되지 않은 결제사입니다.')
            }

            savePaymentReference(
                prepared.paymentId,
                prepared.provider,
                prepared.checkout.paymentId,
            )

            setMessage('결제창을 열고 있습니다.')

            let checkoutResult
            try {
                checkoutResult = await PortOne.requestPayment({
                    ...prepared.checkout,
                    redirectUrl: new URL(
                        `${routes.billingReturn}/${providerSlug}/${prepared.paymentId}/result`,
                        location.origin,
                    ).toString(),
                })
            } catch {
                // 응답 누락·통신 오류를 실패로 단정하지 않고 approve로 재확인한다.
                checkoutResult = undefined
            }

            if (
                checkoutResult?.paymentId &&
                checkoutResult.paymentId !== prepared.checkout.paymentId
            ) {
                setMessage(
                    '결제 식별자가 준비 정보와 달라 서버 상태만 다시 조회합니다.',
                )
                await showServerPayment(prepared.paymentId)
                return
            }

            await confirmAndRefresh(
                prepared.paymentId,
                getConfirmationAction(checkoutResult),
            )

        } catch (requestError) {
            if (reportAccessError(requestError)) return
            setError(requestError)
            const operationInProgress = requestError.code === 'BILLING_OPERATION_IN_PROGRESS'
            setMessage(
                operationInProgress
                    ? '이전 결제가 아직 처리 중입니다. 결제 내역에서 해당 결제를 찾아 같은 결제 결과를 다시 확인해 주세요.'
                    : '',
            )
            if (operationInProgress) {
                try {
                    await refreshPage(0, { preserveFeedback: true })
                } catch {
                    // 기존 결제 안내와 요청 오류를 유지한다.
                }
            }
        } finally {
            setPending(false)
        }
    }

    async function loadPaymentDetail(paymentId) {
        setPending(true)
        setError(null)

        try {
            const payment = await getPayment(paymentId)
            setSelectedPayment(payment)
            setMessage(
                payment.status === 'PENDING'
                    ? '결제 결과를 확인하고 있어요. 결제를 완료했다면 아래 버튼을 눌러 상태를 확인해 주세요. 확인이 끝날 때까지 새 결제를 시작하지 마세요.'
                    : '',
            )
        } catch (requestError) {
            if (reportAccessError(requestError)) return
            setError(requestError)
        } finally {
            setPending(false)
        }
    }

    /** PENDING 결제만 기존 결제 ID로 다시 확인해 새 결제 및 중복 이용권 지급을 막는다. */
    async function reconcilePayment(paymentId) {
        await confirmAndRefresh(paymentId, 'approve')
    }

    /** 신규 환불과 저장된 미확정 시도의 재확인을 구분하고 서버 결과만 표시한다. */
    async function startRefund() {
        if (!selectedPayment || pending) return

        const paymentId = selectedPayment.paymentId
        const sameAttemptExists = hasRefundRequestKey(account.accountId, paymentId)
        if (!selectedPayment.refundable && !sameAttemptExists) return
        if (
            !sameAttemptExists &&
            !window.confirm('이 결제를 전액 환불할까요? 테스트 결제사의 환불 요청이 전송됩니다.')
        ) return

        let requestKey
        try {
            if (sameAttemptExists) {
                // 재확인 중 다른 탭이 확정 키를 지웠다면 새 환불 시도를 만들지 않는다.
                requestKey = await readExistingRefundRequestKey(account.accountId, paymentId)
                if (!requestKey) {
                    setMessage('기존 환불 요청 키가 없어 새 환불 요청은 보내지 않았습니다. 최신 결제 상태를 다시 불러왔습니다.')
                    try {
                        setSelectedPayment(await getPayment(paymentId))
                        await refreshPage(page, { preserveFeedback: true })
                    } catch (refreshError) {
                        if (!reportAccessError(refreshError)) setError(refreshError)
                    }
                    return
                }
            } else {
                requestKey = await readRefundRequestKey(account.accountId, paymentId)
            }
            setRefundAttemptRevision((revision) => revision + 1)
        } catch (requestError) {
            setError(requestError)
            setMessage('환불 요청을 안전하게 준비하지 못했습니다. 다시 시도해 주세요.')
            return
        }
        setPending(true)
        setError(null)
        setMessage('환불 결과를 확인하고 있습니다.')

        let result
        try {
            result = await refundPayment(paymentId, requestKey)
        } catch (requestError) {
            if (reportAccessError(requestError)) {
                setPending(false)
                return
            }
            setError(requestError)

            if (requestError.code === 'PAYMENT_RESULT_UNCONFIRMED') {
                await saveRefundAttemptMode(account.accountId, paymentId, requestKey, 'recheck')
                setRefundAttemptRevision((revision) => revision + 1)
                setMessage('환불 결과가 미확정입니다. 같은 결제 건에서 같은 요청으로 다시 확인해 주세요.')
            } else if (requestError.code === 'BILLING_OPERATION_IN_PROGRESS') {
                await saveRefundAttemptMode(account.accountId, paymentId, requestKey, 'retry')
                setRefundAttemptRevision((revision) => revision + 1)
                setMessage('다른 결제 또는 환불이 처리 중입니다. 새 요청을 시작하지 말고 잠시 후 다시 확인해 주세요.')
            } else if (requestError.code === 'REFUND_NOT_ELIGIBLE') {
                // 서버가 새 시도를 거절했으므로 이 키는 더 이상 미확정 시도에 연결되지 않는다.
                await clearRefundRequestKey(account.accountId, paymentId, requestKey)
                setRefundAttemptRevision((revision) => revision + 1)
                setMessage('환불 요청 시점에 자격 조건이 충족되지 않아 거절됐습니다. 결제 내역과 이용권을 다시 확인해 주세요.')
            } else {
                // 결과를 단정할 수 없는 오류에서는 같은 키를 보존해 안전하게 재확인한다.
                await saveRefundAttemptMode(account.accountId, paymentId, requestKey, 'recheck')
                setRefundAttemptRevision((revision) => revision + 1)
                setMessage('환불 결과를 확정하지 못했습니다. 성공으로 표시하지 않으며 같은 요청으로 다시 확인할 수 있습니다.')
            }

            if (requestError.code === 'PAYMENT_RESULT_UNCONFIRMED'
                || requestError.code === 'BILLING_OPERATION_IN_PROGRESS'
                || requestError.code === 'REFUND_NOT_ELIGIBLE') {
                try {
                    setSelectedPayment(await getPayment(paymentId))
                } catch (refreshError) {
                    reportAccessError(refreshError)
                }
                try {
                    await refreshPage(page, { preserveFeedback: true })
                } catch {
                    // 조회 실패가 환불 결과 안내를 성공 상태로 바꾸지 않게 한다.
                }
            }
            setPending(false)
            return
        }

        if (result.status !== 'SUCCEEDED' && result.status !== 'FAILED') {
            await saveRefundAttemptMode(account.accountId, paymentId, requestKey, 'recheck')
            setRefundAttemptRevision((revision) => revision + 1)
            setError(new Error('환불 결과가 계약된 확정 상태가 아닙니다.'))
            setMessage('환불 결과를 확정하지 못했습니다. 같은 요청으로 다시 확인해 주세요.')
            setPending(false)
            return
        }

        await clearRefundRequestKey(account.accountId, paymentId, requestKey)
        setRefundAttemptRevision((revision) => revision + 1)
        const resultMessage = result.status === 'SUCCEEDED'
            ? '서버에서 전액 환불을 확인했습니다. 결제 내역과 이용권 기간을 갱신합니다.'
            : '환불 실패가 확인됐습니다. 이용권 기간은 유지됩니다. 자격이 남아 있으면 다시 시도할 수 있습니다.'
        setMessage(resultMessage)

        try {
            setSelectedPayment(await getPayment(paymentId))
            await refreshPage(page, { preserveFeedback: true })
        } catch (refreshError) {
            if (!reportAccessError(refreshError)) {
                setError(refreshError)
                setMessage(`${resultMessage} 최신 상태를 불러오지 못했습니다. 새로고침해 주세요.`)
            }
        } finally {
            setPending(false)
        }
    }

    const selectedRefundAttempt = selectedPayment
        ? readRefundAttempt(account.accountId, selectedPayment.paymentId)
        : null
    const selectedHasRefundAttempt = Boolean(selectedRefundAttempt?.requestKey)
    const refundStatusLabel = getRefundStatus(
        selectedPayment?.refundStatus,
        selectedRefundAttempt?.mode,
    )

    if (invalidReturnPath) {
        return (
            <section className="space-y-5">
                <h1 className="page-title">결제 반환 오류</h1>
                <StatusMessage error>
                    결제 반환 주소가 올바르지 않습니다. 이 주소만으로 결제 완료 여부를 판단하지 않았습니다.
                    결제 내역에서 서버에 저장된 상태를 확인해 주세요.
                </StatusMessage>
                <a className="text-[#204d35] underline" href={routes.billing}>
                    결제 내역으로 이동
                </a>
            </section>
        )
    }

    if (account && account.role !== 'OWNER') {
        return (
            <section className="space-y-4">
                <h1 className="page-title">이용권 결제</h1>
                <StatusMessage error>점주 계정에서 이용할 수 있습니다.</StatusMessage>
            </section>
        )
    }

    const totalPages = Math.min(
        MAX_PAGE + 1,
        Math.ceil(totalElements / PAGE_SIZE)
    )

    return (
        <section className="space-y-6">
            <header className="space-y-2">
                <h1 className="page-title">이용권 결제</h1>
                <p className="text-sm text-[#52645a]">
                    테스트 결제와 서버에 저장된 이용권 상태를 확인합니다.
                </p>
            </header>

            <FormError error={error} />
            {message && <StatusMessage>{message}</StatusMessage>}

            <section className="panel" aria-labelledby="billing-plan-title">
                <div className="space-y-2">
                    <h2 id="billing-plan-title" className="text-xl font-bold">
                        30일 이용권
                    </h2>
                    <p className="text-2xl font-bold">{formatAmount(PRICE)}</p>
                    <p className="text-sm text-[#52645a]">
                        결제 승인과 이용권 기간은 서버 조회 결과로 표시됩니다.
                    </p>
                </div>

                <label className="grid gap-2 text-sm font-semibold">
                    테스트 결제사
                    <select
                        className="rounded-lg border border-[#dce4dc] bg-white px-3 py-2.5"
                        value={provider}
                        disabled={pending}
                        onChange={(event) => setProvider(event.target.value)}
                    >
                        <option value="KAKAOPAY">카카오페이</option>
                        <option value="TOSS_PAY">토스페이</option>
                    </select>
                </label>

                <button
                    type="button"
                    className="w-fit rounded-lg bg-[#204d35] px-4 py-2.5 text-sm font-semibold text-white disabled:opacity-50"
                    disabled={pending}
                    onClick={startPayment}
                >
                    {pending ? '처리 중…' : '테스트 결제'}
                </button>
            </section>

            <section className="panel" aria-labelledby="current-entitlement-title">
                <h2 id="current-entitlement-title" className="text-xl font-bold">
                    현재 이용권
                </h2>

                {currentEntitlement ? (
                    <dl className="grid gap-2 text-sm sm:grid-cols-2">
                        <dt className="text-[#52645a]">상태</dt>
                        <dd>{getEntitlementState(currentEntitlement.state)}</dd>
                        <dt className="text-[#52645a]">최종 만료 시각</dt>
                        <dd>{formatDateTime(currentEntitlement.finalExpiresAt)}</dd>
                    </dl>
                ) : (
                    <p className="text-sm text-[#52645a]">
                        이용권 정보를 불러오지 못했습니다.
                    </p>
                )}
            </section>

            <section className="panel min-w-0 w-full" aria-labelledby="payment-history-title">
                <div className="flex min-w-0 flex-wrap items-center justify-between gap-3">
                    <h2 id="payment-history-title" className="text-xl font-bold">
                        결제 내역
                    </h2>
                    <button
                        type="button"
                        className="rounded-lg border border-[#9cb6a3] bg-white px-3 py-2 text-sm font-semibold text-[#204d35] disabled:opacity-50"
                        disabled={pending}
                        onClick={() => {
                            void refreshPage(page).catch(setError)
                        }}
                    >
                        새로고침
                    </button>
                </div>

                {historyLoading ? (
                    <p className="text-sm text-[#52645a]">결제 내역을 불러오는 중입니다.</p>
                ) : !historyLoaded ? (
                    <p className="text-sm text-[#52645a]">결제 내역을 불러오지 못했습니다. 다시 시도해 주세요.</p>
                ) : payments.length === 0 ? (
                    <p className="text-sm text-[#52645a]">결제 내역이 없습니다.</p>
                ) : (
                    <div className="min-w-0 space-y-3">
                    {payments.some((payment) => payment.status === 'PENDING') && (
                        <StatusMessage>
                            결제 결과를 확인하고 있어요. 결제를 완료했다면 아래 버튼을 눌러 상태를 확인해 주세요. 확인이 끝날 때까지 새 결제를 시작하지 마세요.
                        </StatusMessage>
                    )}
                    <div className="w-full min-w-0 max-w-full overflow-x-auto">
                        <table className="w-full min-w-[620px] border-collapse text-left text-sm">
                            <thead>
                            <tr className="border-b border-[#dce4dc] text-[#52645a]">
                                <th className="p-3">결제</th>
                                <th className="p-3">결제사</th>
                                <th className="p-3">금액</th>
                                <th className="p-3">상태</th>
                                <th className="p-3">이용권</th>
                                <th className="p-3">상세</th>
                            </tr>
                            </thead>
                            <tbody>
                            {payments.map((payment) => (
                                <tr
                                    key={payment.paymentId}
                                    className="border-b border-[#edf1ec]"
                                >
                                    <td className="p-3">#{payment.paymentId}</td>
                                    <td className="p-3">
                                        {providerNames[payment.provider] ?? payment.provider}
                                    </td>
                                    <td className="p-3">{formatAmount(payment.amount)}</td>
                                    <td className="p-3">
                                        <div className="grid justify-items-start gap-2">
                                            <span>{getPaymentStatus(payment.status, payment.failureCode)}</span>
                                            {payment.status === 'PENDING' && (
                                                <button
                                                    type="button"
                                                    className="rounded-lg border border-[#9cb6a3] bg-white px-2.5 py-1.5 text-xs font-semibold text-[#204d35] disabled:opacity-50"
                                                    disabled={pending}
                                                    aria-label={`결제 ${payment.paymentId} 같은 결제 결과 다시 확인`}
                                                    onClick={() => {
                                                        void reconcilePayment(payment.paymentId)
                                                    }}
                                                >
                                                    {pending ? '확인 중…' : '같은 결제 결과 다시 확인'}
                                                </button>
                                            )}
                                        </div>
                                    </td>
                                    <td className="p-3">
                                        {payment.entitlement
                                            ? `${formatDateTime(payment.entitlement.startsAt)} ~ ${formatDateTime(payment.entitlement.expiresAt)}`
                                            : '미부여'}
                                    </td>
                                    <td className="p-3">
                                        <button
                                            type="button"
                                            className="text-[#204d35] underline disabled:opacity-50"
                                            disabled={pending}
                                            onClick={() => {
                                                void loadPaymentDetail(payment.paymentId)
                                            }}
                                        >
                                            상세 보기
                                        </button>
                                    </td>
                                </tr>
                            ))}
                            </tbody>
                        </table>
                    </div>
                    </div>
                )}

                <div className="flex items-center justify-between gap-3">
                    <button
                        type="button"
                        className="rounded-lg border border-[#9cb6a3] bg-white px-3 py-2 text-sm text-[#204d35] disabled:opacity-50"
                        disabled={page <= 0 || pending}
                        onClick={() => {
                            void refreshPage(page - 1).catch(setError)
                        }}
                    >
                        이전
                    </button>
                    <span className="text-sm text-[#52645a]">
            {totalPages === 0 ? 0 : page + 1} / {totalPages} 페이지 · 총{' '}
                        {totalElements}건
          </span>
                    <button
                        type="button"
                        className="rounded-lg border border-[#9cb6a3] bg-white px-3 py-2 text-sm text-[#204d35] disabled:opacity-50"
                        disabled={page + 1 >= totalPages || isMaxPage(page) || pending}
                        onClick={() => {
                            void refreshPage(page + 1).catch(setError)
                        }}
                    >
                        다음
                    </button>
                </div>
            </section>

            {selectedPayment && (
                <section className="panel" aria-labelledby="payment-detail-title">
                    <h2 id="payment-detail-title" className="text-xl font-bold">
                        결제 상세
                    </h2>

                    <dl className="grid gap-2 text-sm sm:grid-cols-2">
                        <dt className="text-[#52645a]">결제 번호</dt>
                        <dd>#{selectedPayment.paymentId}</dd>
                        <dt className="text-[#52645a]">결제사</dt>
                        <dd>
                            {providerNames[selectedPayment.provider] ??
                                selectedPayment.provider}
                        </dd>
                        <dt className="text-[#52645a]">금액</dt>
                        <dd>{formatAmount(selectedPayment.amount)}</dd>
                        <dt className="text-[#52645a]">결제 상태</dt>
                        <dd>
                            {getPaymentStatus(
                                selectedPayment.status,
                                selectedPayment.failureCode,
                            )}
                        </dd>
                        <dt className="text-[#52645a]">환불 상태</dt>
                        <dd>{refundStatusLabel}</dd>
                        <dt className="text-[#52645a]">새 환불 요청 자격</dt>
                        <dd>{selectedPayment.refundable ? '가능' : '불가'}</dd>
                        {selectedRefundAttempt?.mode === 'recheck' && (
                            <dd className="text-sm text-[#52645a] sm:col-span-2">
                                브라우저에 같은 요청 키가 저장되어 있어 서버 결과를 다시 확인할 수 있습니다.
                                저장된 키만으로 서버가 환불 요청을 접수했거나 환불이 완료됐다고 판단하지 않습니다.
                            </dd>
                        )}
                        {selectedRefundAttempt?.mode === 'retry' && (
                            <dd className="text-sm text-[#52645a] sm:col-span-2">
                                다른 결제 또는 환불이 처리 중이라는 응답을 받았습니다.
                                처리가 끝난 뒤 저장된 같은 요청 키로 다시 확인해 주세요.
                            </dd>
                        )}
                        <dd className="text-sm text-[#52645a] sm:col-span-2">
                            환불은 획득 후 24시간 이내의 최신 미환불 이용권 결제만 신청할 수 있습니다.
                            화면의 가능 여부는 조회 시점 기준이며, 서버가 요청할 때 다시 확인합니다.
                        </dd>
                    </dl>

                    {selectedPayment.entitlement ? (
                        <div className="rounded-lg bg-[#f5f7f3] p-4 text-sm">
                            <h3 className="mb-2 font-semibold">부여된 이용권 기간</h3>
                            <p>
                                시작: {formatDateTime(selectedPayment.entitlement.startsAt)}
                            </p>
                            <p>
                                만료: {formatDateTime(selectedPayment.entitlement.expiresAt)}
                            </p>
                        </div>
                    ) : (
                        <p className="text-sm text-[#52645a]">
                            이 결제에 연결된 이용권이 없습니다.
                        </p>
                    )}

                    {selectedPayment.status === 'PENDING' && (
                        <button
                            type="button"
                            className="w-fit rounded-lg bg-[#204d35] px-4 py-2.5 text-sm font-semibold text-white disabled:opacity-50"
                            disabled={pending}
                            onClick={() => {
                                void reconcilePayment(selectedPayment.paymentId)
                            }}
                        >
                            같은 결제 결과 다시 확인
                        </button>
                    )}

                    {(selectedPayment.refundable || selectedHasRefundAttempt) && (
                        <button
                            type="button"
                            className="w-fit rounded-lg border border-[#9cb6a3] bg-white px-4 py-2.5 text-sm font-semibold text-[#204d35] disabled:opacity-50"
                            disabled={pending}
                            onClick={() => {
                                void startRefund()
                            }}
                        >
                            {pending
                                ? '환불 확인 중…'
                                : !selectedHasRefundAttempt
                                    ? '전액 환불 요청'
                                    : selectedRefundAttempt?.mode === 'retry'
                                        ? '같은 요청으로 다시 시도'
                                        : '같은 환불 결과 다시 확인'}
                        </button>
                    )}
                </section>
            )}
        </section>
    )
}
