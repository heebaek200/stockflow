import { useState } from 'react'
import * as PortOne from '@portone/browser-sdk/v2'
import { requestWithSession } from '../../auth/session.js'

async function sendPaymentRequest(path, accessToken, body, idempotencyKey) {
    const headers = {
        Authorization: `Bearer ${accessToken}`,
    }

    if (body) {
        headers['Content-Type'] = 'application/json'
    }

    if (idempotencyKey) {
        headers['Idempotency-Key'] = idempotencyKey
    }

    const response = await fetch(path, {
        method: 'POST',
        headers,
        body: body ? JSON.stringify(body) : undefined,
    })

    const result = await response.json()

    if (!response.ok) {
        throw new Error(result.message || '요청을 처리하지 못했어.')
    }

    return result.data
}

export function PaymentSmokeTest() {
    const [message, setMessage] = useState('')

    async function payWithKakao() {
        setMessage('결제를 준비하고 있어.')

        try {
            const prepared = await requestWithSession((accessToken) =>
                sendPaymentRequest(
                    '/api/payments',
                    accessToken,
                    { provider: 'KAKAOPAY' },
                    crypto.randomUUID()
                )
            )

            const checkoutResult = await PortOne.requestPayment(prepared.checkout)

            let action = 'approve'

            if (checkoutResult?.code === 'USER_CANCEL') {
                action = 'checkout-cancellation'
            } else if (checkoutResult?.code) {
                action = 'checkout-failure'
            }

            const confirmed = await requestWithSession((accessToken) =>
                sendPaymentRequest(
                    `/api/payments/${prepared.paymentId}/${action}`,
                    accessToken
                )
            )

            setMessage(`결제 결과: ${confirmed.status}`)
        } catch (error) {
            setMessage(error.message || '결제 결과를 확인하지 못했어.')
        }
    }

    return (
        <section>
            <h1>결제 시험</h1>
            <button type="button" onClick={payWithKakao}>
                카카오페이 테스트
            </button>
            <p>{message}</p>
        </section>
    )
}
/* 추가 */