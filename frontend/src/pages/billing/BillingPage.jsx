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
} from '../../api/billingApi.js'
import { routes } from '../../app/routes.js'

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

function formatAmount(amount) {
    return `${Number(amount ?? 0).toLocaleString('ko-KR')}원`
}

function readPrepareAttempt(provider) {
    try {
        const saved = JSON.parse(sessionStorage.getItem(PREPARE_KEY))
        if (saved?.provider === provider && saved?.requestKey) return saved
    } catch {
        // 저장된 요청 키가 잘못된 경우 새 결제 시도 키를 만든다.
    }

    const attempt = {
        provider,
        requestKey: crypto.randomUUID(),
    }
    sessionStorage.setItem(PREPARE_KEY, JSON.stringify(attempt))
    return attempt
}

function clearPrepareAttempt(paymentId) {
    try {
        const saved = JSON.parse(sessionStorage.getItem(PREPARE_KEY))
        if (String(saved?.paymentId) === String(paymentId)) {
            sessionStorage.removeItem(PREPARE_KEY)
        }
    } catch {
        sessionStorage.removeItem(PREPARE_KEY)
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

export function BillingPage({ account, returnParams, invalidReturnPath = false }) {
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
    const handledReturn = useRef(false)

    const refreshPage = useCallback(async (targetPage = 0) => {
        setError(null)
        setHistoryLoading(true)

        try {
            const [paymentResult, entitlementResult] = await Promise.all([
                getPayments({ page: targetPage, size: PAGE_SIZE }),
                getCurrentEntitlement(),
            ])

            setPayments(paymentResult.items ?? [])
            setPage(paymentResult.page ?? targetPage)
            setTotalElements(paymentResult.totalElements ?? 0)
            setCurrentEntitlement(entitlementResult)
            setHistoryLoaded(true)
        } finally {
            setHistoryLoading(false)
        }
    }, [])

    useEffect(() => {
        if (account?.role !== 'OWNER' || invalidReturnPath) return

        void refreshPage(0).catch(setError)
    }, [account?.role, invalidReturnPath, refreshPage])

    const showServerPayment = useCallback(async (paymentId) => {
        const payment = await getPayment(paymentId)
        setSelectedPayment(payment)
        await refreshPage()
        return payment
    }, [refreshPage])

    const confirmAndRefresh = useCallback(async (paymentId, action) => {
        setPending(true)
        setError(null)

        try {
            const payment = await confirmPaymentResult(paymentId, action)
            if (payment.status === 'APPROVED' || payment.status === 'FAILED') {
                clearPrepareAttempt(paymentId)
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
            setError(requestError)
            setMessage(
                requestError.code === 'PAYMENT_RESULT_UNCONFIRMED'
                    ? '결제 결과를 확인 중입니다. 잠시 후 같은 결제 건을 다시 확인해 주세요.'
                    : '',
            )
            return null
        } finally {
            setPending(false)
        }
    }, [refreshPage])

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
                payment = await getPayment(internalPaymentId)
            } catch (requestError) {
                setError(requestError)
                return
            }

            setSelectedPayment(payment)

            if (payment.provider !== expectedProvider) {
                setMessage('결제사 정보가 결제 내역과 일치하지 않습니다.')
                await refreshPage()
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
                await refreshPage()
                return
            }

            if (payment.status === 'PENDING') {
                // 모바일 반환의 outcome은 result로 고정이다. 쿼리 코드로
                // 취소·실패를 추측하지 않고 동일 결제를 서버에서 재확인한다.
                await confirmAndRefresh(internalPaymentId, 'approve')
            } else {
                clearPrepareAttempt(internalPaymentId)
                setMessage(`서버 결제 상태: ${getPaymentStatus(payment.status, payment.failureCode)}`)
                await refreshPage()
            }

        }

        void handleReturn().catch(setError)
    }, [
        account?.role,
        invalidReturnPath,
        returnParams,
        confirmAndRefresh,
        refreshPage,
    ])

    async function startPayment() {
        if (pending) return

        setPending(true)
        setError(null)
        setMessage('결제를 준비하고 있습니다.')

        try {
            const attempt = readPrepareAttempt(provider)
            const prepared = await preparePayment(provider, attempt.requestKey)
            sessionStorage.setItem(
                PREPARE_KEY,
                JSON.stringify({ ...attempt, paymentId: String(prepared.paymentId) }),
            )

            if (!prepared.checkout) {
                if (prepared.status === 'APPROVED' || prepared.status === 'FAILED') {
                    clearPrepareAttempt(prepared.paymentId)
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
            setError(requestError)
            setMessage('')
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
                    ? '결제 상태가 처리 중입니다. 서버에 같은 결제 건을 재확인할 수 있습니다.'
                    : '',
            )
        } catch (requestError) {
            setError(requestError)
        } finally {
            setPending(false)
        }
    }

    async function reconcilePayment(paymentId) {
        await confirmAndRefresh(paymentId, 'approve')
    }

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

    const totalPages = Math.ceil(totalElements / PAGE_SIZE)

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

            <section className="panel" aria-labelledby="payment-history-title">
                <div className="flex flex-wrap items-center justify-between gap-3">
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
                    <div className="overflow-x-auto">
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
                                        {getPaymentStatus(payment.status, payment.failureCode)}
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
                        disabled={page + 1 >= totalPages || pending}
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
                        <dd>{selectedPayment.refundStatus ?? '환불 이력 없음'}</dd>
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

                    {/* 환불 실행 UI는 범위에서 제외. 환불 담당자가 이 상세 영역에 연결한다. */}
                    <div data-refund-action-target={selectedPayment.paymentId} />
                </section>
            )}
        </section>
    )
}
