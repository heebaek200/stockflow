import { useState } from 'react'
import * as PortOne from '@portone/browser-sdk/v2'
import { requestWithSession } from '../../auth/session.js'

async function apiRequest(path, accessToken, options = {}) {
    const { method = 'GET', body, idempotencyKey } = options
    const headers = {
        Authorization: `Bearer ${accessToken}`,
    }

    if (body !== undefined) {
        headers['Content-Type'] = 'application/json'
    }

    if (idempotencyKey) {
        headers['Idempotency-Key'] = idempotencyKey
    }

    const response = await fetch(path, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
    })

    const result = await response.json()

    if (!response.ok) {
        throw new Error(result.message || '요청을 처리하지 못했습니다.')
    }

    return result.data
}

function formatDateTime(value) {
    if (!value) {
        return '없음'
    }

    return new Intl.DateTimeFormat('ko-KR', {
        timeZone: 'Asia/Seoul',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
        second: '2-digit',
        hourCycle: 'h23',
    }).format(new Date(value))
}

function getValidityDays(entitlement) {
    if (!entitlement?.startsAt || !entitlement?.expiresAt) {
        return null
    }

    const milliseconds =
        Date.parse(entitlement.expiresAt) - Date.parse(entitlement.startsAt)

    return Math.round(milliseconds / (24 * 60 * 60 * 1000))
}

function getProviderName(provider) {
    if (provider === 'KAKAOPAY') {
        return '카카오페이'
    }

    if (provider === 'TOSS_PAY') {
        return '토스페이'
    }

    return provider
}

export function PaymentSmokeTest() {
    const [message, setMessage] = useState('')
    const [payments, setPayments] = useState([])
    const [currentEntitlement, setCurrentEntitlement] = useState(null)
    const [selectedPayment, setSelectedPayment] = useState(null)

    async function pay(provider) {
        setMessage('결제를 준비하고 있습니다.')
        setSelectedPayment(null)

        try {
            const prepared = await requestWithSession((accessToken) =>
                apiRequest('/api/payments', accessToken, {
                    method: 'POST',
                    body: { provider },
                    idempotencyKey: crypto.randomUUID(),
                })
            )

            const checkoutResult = await PortOne.requestPayment(prepared.checkout)

            let action = 'approve'

            if (checkoutResult?.code === 'USER_CANCEL') {
                action = 'checkout-cancellation'
            } else if (checkoutResult?.code) {
                action = 'checkout-failure'
            }

            const confirmed = await requestWithSession((accessToken) =>
                apiRequest(
                    `/api/payments/${prepared.paymentId}/${action}`,
                    accessToken,
                    { method: 'POST' }
                )
            )

            setMessage(`결제 결과: ${confirmed.status}`)
            await loadPayments(false)
        } catch (error) {
            setMessage(error.message || '결제 결과를 확인하지 못했습니다.')
        }
    }

    async function loadPayments(showMessage = true) {
        try {
            const paymentResult = await requestWithSession((accessToken) =>
                apiRequest('/api/payments?page=0&size=20', accessToken)
            )
            setPayments(paymentResult.items || [])

            const entitlementResult = await requestWithSession((accessToken) =>
                apiRequest('/api/entitlements/current', accessToken)
            )
            setCurrentEntitlement(entitlementResult)

            if (showMessage) {
                setMessage(
                    `결제 내역 ${paymentResult.totalElements}건을 불러왔습니다.`
                )
            }
        } catch (error) {
            setMessage(error.message || '내역을 불러오지 못했습니다.')
        }
    }

    async function loadPaymentDetail(paymentId) {
        try {
            const result = await requestWithSession((accessToken) =>
                apiRequest(`/api/payments/${paymentId}`, accessToken)
            )

            setSelectedPayment(result)
            setMessage(`결제 ${paymentId} 상세를 불러왔습니다.`)
        } catch (error) {
            setMessage(error.message || '결제 상세를 불러오지 못했습니다.')
        }
    }

    const entitlementPayments = payments
        .filter((payment) => payment.entitlement)
        .sort(
            (a, b) =>
                Date.parse(a.entitlement.startsAt) -
                Date.parse(b.entitlement.startsAt)
        )

    return (
        <section>
            <h1>결제 및 이용권 기간 시험</h1>

            <button type="button" onClick={() => pay('KAKAOPAY')}>
                카카오페이 테스트
            </button>

            <button type="button" onClick={() => pay('TOSS_PAY')}>
                토스페이 테스트
            </button>

            <button type="button" onClick={() => loadPayments()}>
                결제와 이용권 새로고침
            </button>

            <p>{message}</p>

            <h2>현재 이용권</h2>

            {currentEntitlement ? (
                <p>
                    상태: {currentEntitlement.state}
                    {' / '}
                    최종 만료: {formatDateTime(currentEntitlement.finalExpiresAt)}
                </p>
            ) : (
                <p>새로고침을 눌러 현재 이용권을 확인해 주세요.</p>
            )}

            <h2>결제 내역</h2>

            {payments.length === 0 ? (
                <p>결제 내역이 없습니다.</p>
            ) : (
                <ul>
                    {payments.map((payment) => (
                        <li key={payment.paymentId}>
                            결제 #{payment.paymentId}
                            {' / '}
                            {getProviderName(payment.provider)}
                            {' / '}
                            {payment.amount?.toLocaleString()}원
                            {' / 상태: '}
                            {payment.status}
                            {' '}
                            <button
                                type="button"
                                onClick={() => loadPaymentDetail(payment.paymentId)}
                            >
                                상세 보기
                            </button>
                        </li>
                    ))}
                </ul>
            )}

            <h2>이용권 기간 비교</h2>

            {entitlementPayments.length === 0 ? (
                <p>승인된 결제에 연결된 이용권이 아직 없습니다.</p>
            ) : (
                <ol>
                    {entitlementPayments.map((payment, index) => {
                        const entitlement = payment.entitlement

                        return (
                            <li key={payment.paymentId}>
                                <p>
                                    {index + 1}번째 구매
                                    {' / '}
                                    {getProviderName(payment.provider)}
                                    {' / '}
                                    결제 #{payment.paymentId}
                                </p>
                                <p>
                                    획득 시각: {formatDateTime(entitlement.acquiredAt)}
                                </p>
                                <p>
                                    이용 시작: {formatDateTime(entitlement.startsAt)}
                                </p>
                                <p>
                                    이용 만료: {formatDateTime(entitlement.expiresAt)}
                                </p>
                                <p>
                                    이용 기간: {getValidityDays(entitlement)}일
                                </p>
                            </li>
                        )
                    })}
                </ol>
            )}

            {selectedPayment && (
                <section>
                    <h2>선택한 결제 상세</h2>
                    <p>결제 번호: {selectedPayment.paymentId}</p>
                    <p>결제사: {getProviderName(selectedPayment.provider)}</p>
                    <p>금액: {selectedPayment.amount?.toLocaleString()}원</p>
                    <p>결제 상태: {selectedPayment.status}</p>

                    {selectedPayment.entitlement ? (
                        <>
                            <p>
                                이용 시작:{' '}
                                {formatDateTime(selectedPayment.entitlement.startsAt)}
                            </p>
                            <p>
                                이용 만료:{' '}
                                {formatDateTime(selectedPayment.entitlement.expiresAt)}
                            </p>
                            <p>
                                이용 기간:{' '}
                                {getValidityDays(selectedPayment.entitlement)}일
                            </p>
                        </>
                    ) : (
                        <p>이 결제에는 아직 이용권이 연결되지 않았습니다.</p>
                    )}
                </section>
            )}
        </section>
    )
}
/* 전체 코드 추가 */