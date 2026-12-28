import { localizedDateTimeFormat } from "../../i18n/format.js"
import { t } from '../../i18n/index.js'
import { useState } from 'react'
import * as PortOne from '@portone/browser-sdk/v2'
import {
    confirmPaymentResult,
    getCurrentEntitlement,
    getPayment,
    getPayments,
    preparePayment,
} from '../../api/billingApi.js'

function formatDateTime(value) {
    if (!value) {
        return t("billingpanels.none")
    }

    return localizedDateTimeFormat({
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
        return t("billingpanels.kakaopay")
    }

    if (provider === 'TOSS_PAY') {
        return t("billingpanels.tossPay")
    }

    return provider
}

export function PaymentSmokeTest() {
    const [message, setMessage] = useState('')
    const [payments, setPayments] = useState([])
    const [currentEntitlement, setCurrentEntitlement] = useState(null)
    const [selectedPayment, setSelectedPayment] = useState(null)

    async function pay(provider) {
        setMessage(t("billingpage.preparingPayment"))
        setSelectedPayment(null)

        try {
            const requestKey = crypto.randomUUID()
            const prepared = await preparePayment(provider, requestKey)

            const checkoutResult = await PortOne.requestPayment(prepared.checkout)

            let action = 'approve'

            if (checkoutResult?.code === 'USER_CANCEL') {
                action = 'checkout-cancellation'
            } else if (checkoutResult?.code) {
                action = 'checkout-failure'
            }

            const confirmed = await confirmPaymentResult(prepared.paymentId, action)

            setMessage(t("paymentsmoketest.paymentResult", { v0: confirmed.status }))
            await loadPayments(false)
        } catch (error) {
            setMessage(error.message || t("paymentsmoketest.unableToVerifyPaymentResults"))
        }
    }

    async function loadPayments(showMessage = true) {
        try {
            const paymentResult = await getPayments({ page: 0, size: 20 })
            setPayments(paymentResult.items || [])

            const entitlementResult = await getCurrentEntitlement()
            setCurrentEntitlement(entitlementResult)

            if (showMessage) {
                setMessage(
                    t("paymentsmoketest.loadedPaymentRecords", { v0: paymentResult.totalElements })
                )
            }
        } catch (error) {
            setMessage(error.message || t("paymentsmoketest.unableToLoadRecords"))
        }
    }

    async function loadPaymentDetail(paymentId) {
        try {
            const result = await getPayment(paymentId)

            setSelectedPayment(result)
            setMessage(t("paymentsmoketest.loadedPaymentDetails", { v0: paymentId }))
        } catch (error) {
            setMessage(error.message || t("paymentsmoketest.unableToLoadPaymentDetails"))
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
            <h1>{t("paymentsmoketest.paymentAndSubscriptionPeriodTest")}</h1>

            <button type="button" onClick={() => pay('KAKAOPAY')}>{t("paymentsmoketest.kakaopayTest")}</button>

            <button type="button" onClick={() => pay('TOSS_PAY')}>{t("paymentsmoketest.tossPayTest")}</button>

            <button type="button" onClick={() => loadPayments()}>{t("paymentsmoketest.refreshPaymentsAndSubscription")}</button>

            <p>{message}</p>

            <h2>{t("billingpanels.currentSubscription")}</h2>

            {currentEntitlement ? (
                <p>{t("paymentsmoketest.status") + " "}{currentEntitlement.state}
                    {' / '}{t("paymentsmoketest.finalExpiry") + " "}{formatDateTime(currentEntitlement.finalExpiresAt)}
                </p>
            ) : (
                <p>{t("paymentsmoketest.refreshToCheckYourCurrentSubscription")}</p>
            )}

            <h2>{t("billingpanels.paymentHistory")}</h2>

            {payments.length === 0 ? (
                <p>{t("billingpanels.noPaymentHistory")}</p>
            ) : (
                <ul>
                    {payments.map((payment) => (
                        <li key={payment.paymentId}>{t("paymentsmoketest.payment")}{payment.paymentId}
                            {' / '}
                            {getProviderName(payment.provider)}
                            {' / '}
                            {payment.amount?.toLocaleString()}{t("paymentsmoketest.krw")}{" " + t("paymentsmoketest.statusContext269") + " "}
                            {payment.status}
                            {' '}
                            <button
                                type="button"
                                onClick={() => loadPaymentDetail(payment.paymentId)}
                            >{t("billingpanels.viewDetails")}</button>
                        </li>
                    ))}
                </ul>
            )}

            <h2>{t("paymentsmoketest.compareSubscriptionPeriods")}</h2>

            {entitlementPayments.length === 0 ? (
                <p>{t("paymentsmoketest.noSubscriptionIsLinkedToTheApprovedPaymentYet")}</p>
            ) : (
                <ol>
                    {entitlementPayments.map((payment, index) => {
                        const entitlement = payment.entitlement

                        return (
                            <li key={payment.paymentId}>
                                <p>
                                    {index + 1}{t("paymentsmoketest.purchaseNumber")}{' / '}
                                    {getProviderName(payment.provider)}
                                    {' / '}{t("paymentsmoketest.payment")}{payment.paymentId}
                                </p>
                                <p>{t("paymentsmoketest.acquired") + " "}{formatDateTime(entitlement.acquiredAt)}
                                </p>
                                <p>{t("paymentsmoketest.starts") + " "}{formatDateTime(entitlement.startsAt)}
                                </p>
                                <p>{t("paymentsmoketest.expires") + " "}{formatDateTime(entitlement.expiresAt)}
                                </p>
                                <p>{t("paymentsmoketest.duration") + " "}{getValidityDays(entitlement)}{t("paymentsmoketest.days")}</p>
                            </li>
                        )
                    })}
                </ol>
            )}

            {selectedPayment && (
                <section>
                    <h2>{t("paymentsmoketest.selectedPaymentDetails")}</h2>
                    <p>{t("paymentsmoketest.paymentNumber") + " "}{selectedPayment.paymentId}</p>
                    <p>{t("paymentsmoketest.provider") + " "}{getProviderName(selectedPayment.provider)}</p>
                    <p>{t("paymentsmoketest.amount") + " "}{selectedPayment.amount?.toLocaleString()}{t("paymentsmoketest.krw")}</p>
                    <p>{t("paymentsmoketest.paymentStatus") + " "}{selectedPayment.status}</p>

                    {selectedPayment.entitlement ? (
                        <>
                            <p>{t("paymentsmoketest.starts")}{' '}
                                {formatDateTime(selectedPayment.entitlement.startsAt)}
                            </p>
                            <p>{t("paymentsmoketest.expires")}{' '}
                                {formatDateTime(selectedPayment.entitlement.expiresAt)}
                            </p>
                            <p>{t("paymentsmoketest.duration")}{' '}
                                {getValidityDays(selectedPayment.entitlement)}{t("paymentsmoketest.days")}</p>
                        </>
                    ) : (
                        <p>{t("paymentsmoketest.noSubscriptionIsLinkedToThisPaymentYet")}</p>
                    )}
                </section>
            )}
        </section>
    )
}
/* 전체 코드 추가 */
