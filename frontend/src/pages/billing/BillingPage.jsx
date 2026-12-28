import { t } from '../../i18n/index.js'
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import * as PortOne from '@portone/browser-sdk/v2'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { BillingSummary, getPaymentStatus, PaymentDetail, PaymentHistory, RefundConfirmation } from './BillingPanels.jsx'
import { useDialog } from '../../components/ui/Dialogs.jsx'
import {
    confirmPaymentResult,
    getCurrentEntitlement,
    getPayment,
    getPayments,
    preparePayment,
    refundPayment,
} from '../../api/billingApi.js'
import { routes } from '../../app/routes.js'
import { createPageRequest } from '../../async/createPageRequest.js'
import { DEFAULT_PAGE_SIZE } from '../../utils/pagination.js'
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

const PREPARE_KEY = 'stockflow.billing.prepare'
const PAYMENT_REF_PREFIX = 'stockflow.billing.payment.'

const providerSlugs = {
    KAKAOPAY: 'kakaopay',
    TOSS_PAY: 'toss-pay',
}

const slugProviders = {
    kakaopay: 'KAKAOPAY',
    'toss-pay': 'TOSS_PAY',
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

/** 결제 준비·반환과 환불 시도의 상태를 보존하고 서버가 확인한 결과만 표시한다. */
export function BillingPage({ account, returnParams, invalidReturnPath = false, onApiError }) {
    const [provider, setProvider] = useState('KAKAOPAY')
    const historyRequest = useMemo(() => createPageRequest(async ({ page, size, signal }) => {
        const [payments, entitlement] = await Promise.all([
            getPayments({ page, size, signal }),
            getCurrentEntitlement({ signal }),
        ])
        return { ...payments, entitlement }
    }, { keepPreviousDataOnRefresh: true }), [account?.accountId])
    const paymentHistory = useSyncExternalStore(historyRequest.subscribe, historyRequest.getSnapshot, historyRequest.getSnapshot)
    const [requestedPage, setRequestedPage] = useState(0)
    const page = paymentHistory.error ? requestedPage : paymentHistory.data?.page ?? requestedPage
    const historyLoaded = Boolean(paymentHistory.data && !paymentHistory.error)
    const historyLoading = paymentHistory.pending || paymentHistory.refreshing
    const currentEntitlement = historyLoaded && !historyLoading ? paymentHistory.data.entitlement : null
    const [selectedPayment, setSelectedPayment] = useState(null)
    const [message, setMessage] = useState('')
    const [error, setError] = useState(null)
    const [pending, setPending] = useState(false)
    const [, setRefundAttemptRevision] = useState(0)
    const handledReturn = useRef(false)
    const refundOperation = useRef(null)
    const { confirm } = useDialog(selectedPayment)

    // 결제 상세나 계정이 바뀐 뒤 잠금이 풀리더라도 이전 화면의 환불을 시작하지 않는다.
    useLayoutEffect(() => () => refundOperation.current?.abort(), [account?.accountId, selectedPayment?.paymentId])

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
        setRequestedPage(targetPage)
        const result = await historyRequest.load({ page: targetPage, signal })
        if (result?.status === 'error' && !signal?.aborted) {
            reportAccessError(result.error)
            throw result.error
        }
    }, [historyRequest, reportAccessError])

    useEffect(() => historyRequest.cancel, [historyRequest])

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
                    ? t("billingpage.theServerConfirmedPaymentApproval")
                    : payment.status === 'FAILED'
                        ? getPaymentStatus(payment.status, payment.failureCode)
                        : t("billingpage.paymentIsNotYetConfirmedCheckTheSamePayment"),
            )
            await refreshPage()
            return payment
        } catch (requestError) {
            if (reportAccessError(requestError)) return null
            setError(requestError)
            const resultUnconfirmed = requestError.code === 'PAYMENT_RESULT_UNCONFIRMED'
            setMessage(
                resultUnconfirmed
                    ? t("billingpage.checkingPaymentResultsCheckTheSamePaymentAgainShortly")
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
        let completed = false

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
                setMessage(t("billingpage.unableToVerifyThePaymentReturnPath"))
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
                setMessage(t("billingpage.paymentProviderInformationDoesNotMatchPaymentRecords"))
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
                    t("billingpage.providerReturnInformationCouldNotBeMatchedOnlySaved"),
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
                setMessage(t("billingpage.serverPaymentStatus", { v0: getPaymentStatus(payment.status, payment.failureCode) }))
                await refreshPage(0, { signal: controller.signal })
            }

        }

        void handleReturn().catch((requestError) => {
            if (controller.signal.aborted) return
            if (!reportAccessError(requestError)) setError(requestError)
        }).finally(() => {
            completed = true
        })
        return () => {
            controller.abort()
            // Strict Mode의 Effect 재실행은 첫 반환 조회를 취소하므로 다음 실행을 허용한다.
            if (!completed) handledReturn.current = false
        }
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
        setMessage(t("billingpage.preparingPayment"))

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
                    t("billingpage.serverStatusOfTheExistingPayment", { v0: getPaymentStatus(prepared.status) }),
                )
                await showServerPayment(prepared.paymentId)
                return
            }

            const providerSlug = providerSlugs[prepared.provider]
            if (!providerSlug) {
                throw new Error(t("billingpage.undefinedPaymentProvider"))
            }

            savePaymentReference(
                prepared.paymentId,
                prepared.provider,
                prepared.checkout.paymentId,
            )

            setMessage(t("billingpage.openingPaymentWindow"))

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
                    t("billingpage.thePaymentIdDiffersFromPreparedInformationRecheckingServer"),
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
                    ? t("billingpage.thePreviousPaymentIsStillProcessingFindItIn")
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

    /** 상세 조회가 실패해도 이전 결제 안내가 새 결제의 결과로 보이지 않게 한다. */
    async function loadPaymentDetail(paymentId) {
        setPending(true)
        setMessage('')
        setError(null)

        try {
            const payment = await getPayment(paymentId)
            setSelectedPayment(payment)
            setMessage(
                payment.status === 'PENDING'
                    ? t("billingpage.checkingPaymentResultsIfYouCompletedPaymentUseThe")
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

    /** 확인 대기부터 갱신 완료까지 한 번만 실행하며 미확정 요청은 기존 키로 재확인한다. */
    async function startRefund() {
        if (!selectedPayment || pending || refundOperation.current) return

        const paymentId = selectedPayment.paymentId
        const operation = new AbortController()
        refundOperation.current = operation
        try {
            const sameAttemptExists = Boolean(selectedRefundAttempt?.requestKey) || hasRefundRequestKey(account.accountId, paymentId)
            if (!selectedPayment.refundable && !sameAttemptExists) return
            if (!sameAttemptExists) {
                const accepted = await confirm(<RefundConfirmation payment={selectedPayment} />,
                    { title: t("billingpage.confirmFullRefund"), danger: true })
                if (!accepted || operation.signal.aborted) return
            }
            setPending(true)
            await processRefund(paymentId, sameAttemptExists, operation.signal)
        } catch (failure) {
            setError(failure)
            setMessage(t("billingpage.unableToSaveRefundProcessingStatusCheckResultsIn"))
        } finally {
            refundOperation.current = null
            setPending(false)
        }
    }

    /** 요청 키를 확보한 뒤에만 전송한다. 전송 이후의 확정 여부는 서버 응답을 따른다. */
    async function processRefund(paymentId, sameAttemptExists, signal) {
        let requestKey
        try {
            if (sameAttemptExists) {
                // 재확인 중 다른 탭이 확정 키를 지웠다면 새 환불 시도를 만들지 않는다.
                requestKey = await readExistingRefundRequestKey(account.accountId, paymentId)
                if (signal.aborted) return
                if (!requestKey) {
                    setMessage(t("billingpage.noExistingRefundRequestKeyWasFoundSoNo"))
                    try {
                        setSelectedPayment(await getPayment(paymentId))
                        await refreshPage(page, { preserveFeedback: true })
                    } catch (refreshError) {
                        if (!reportAccessError(refreshError)) setError(refreshError)
                    }
                    return
                }
            } else {
                requestKey = await readRefundRequestKey(account.accountId, paymentId, signal)
                if (signal.aborted) return
            }
            setRefundAttemptRevision((revision) => revision + 1)
        } catch (requestError) {
            setError(requestError)
            setMessage(t("billingpage.unableToPrepareTheRefundRequestSafelyPleaseTry"))
            return
        }
        setError(null)
        setMessage(t("billingpage.checkingRefundResults"))

        let result
        try {
            result = await refundPayment(paymentId, requestKey)
        } catch (requestError) {
            if (reportAccessError(requestError)) return
            setError(requestError)

            if (requestError.code === 'PAYMENT_RESULT_UNCONFIRMED') {
                await saveRefundAttemptMode(account.accountId, paymentId, requestKey, 'recheck')
                setRefundAttemptRevision((revision) => revision + 1)
                setMessage(t("billingpage.refundResultsAreUnconfirmedRecheckUsingTheSameRequest"))
            } else if (requestError.code === 'BILLING_OPERATION_IN_PROGRESS') {
                await saveRefundAttemptMode(account.accountId, paymentId, requestKey, 'retry')
                setRefundAttemptRevision((revision) => revision + 1)
                setMessage(t("billingpage.anotherPaymentOrRefundIsProcessingDoNotStart"))
            } else if (requestError.code === 'REFUND_NOT_ELIGIBLE') {
                // 서버가 새 시도를 거절했으므로 이 키는 더 이상 미확정 시도에 연결되지 않는다.
                await clearRefundRequestKey(account.accountId, paymentId, requestKey)
                setRefundAttemptRevision((revision) => revision + 1)
                setMessage(t("billingpage.refundEligibilityWasNotMetAtRequestTimeCheck"))
            } else {
                // 결과를 단정할 수 없는 오류에서는 같은 키를 보존해 안전하게 재확인한다.
                await saveRefundAttemptMode(account.accountId, paymentId, requestKey, 'recheck')
                setRefundAttemptRevision((revision) => revision + 1)
                setMessage(t("billingpage.refundCouldNotBeConfirmedAndIsNotShown"))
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
            return
        }

        if (result.status !== 'SUCCEEDED' && result.status !== 'FAILED') {
            await saveRefundAttemptMode(account.accountId, paymentId, requestKey, 'recheck')
            setRefundAttemptRevision((revision) => revision + 1)
            setError(new Error(t("billingpage.refundResultIsNotADefinedFinalState")))
            setMessage(t("billingpage.unableToConfirmTheRefundResultCheckAgainUsing"))
            return
        }

        // 확정 후 상세 재조회가 실패해도 이미 환불된 결제의 신규 요청 버튼은 다시 표시하지 않는다.
        if (result.status === 'SUCCEEDED') {
            const refunded = payment => payment?.paymentId === paymentId
                ? { ...payment, refundStatus: result.status, refundable: false } : payment
            setSelectedPayment(refunded)
            const current = historyRequest.getSnapshot().data
            if (current) historyRequest.setData({ ...current, items: current.items.map(refunded) })
        }
        await clearRefundRequestKey(account.accountId, paymentId, requestKey)
        setRefundAttemptRevision((revision) => revision + 1)
        const resultMessage = result.status === 'SUCCEEDED'
            ? t("billingpage.theServerConfirmedTheFullRefundRefreshingPaymentsAnd")
            : t("billingpage.refundFailureConfirmedSubscriptionDatesAreUnchangedRetryIf")
        setMessage(resultMessage)

        try {
            setSelectedPayment(await getPayment(paymentId))
            await refreshPage(page, { preserveFeedback: true })
        } catch (refreshError) {
            if (!reportAccessError(refreshError)) {
                setError(refreshError)
                setMessage(t("billingpage.unableToLoadCurrentStatusPleaseRefresh", { v0: resultMessage }))
            }
        }
    }

    if (invalidReturnPath) {
        return (
            <section className="space-y-5">
                <h1 className="page-title">{t("billingpage.paymentReturnError")}</h1>
                <StatusMessage error>{t("billingpage.invalidPaymentReturnAddressItWasNotUsedTo")}</StatusMessage>
                <a className="text-accent underline" href={routes.billing}>{t("billingpage.goToPaymentHistory")}</a>
            </section>
        )
    }

    if (account && account.role !== 'OWNER') {
        return (
            <section className="space-y-4">
                <h1 className="page-title">{t("billingpage.subscriptionPayment")}</h1>
                <StatusMessage error>{t("billingpage.availableToOwnerAccounts")}</StatusMessage>
            </section>
        )
    }

    // 저장소가 차단된 경우 조회는 유지하되 미확정 요청을 신규 환불로 오인하지 않는다.
    let selectedRefundAttempt
    let storageError = false
    if (selectedPayment) {
        try {
            selectedRefundAttempt = readRefundAttempt(account.accountId, selectedPayment.paymentId)
        } catch {
            storageError = true
        }
    }

    function closeDetail() {
        setSelectedPayment(null)
        setMessage('')
        setError(null)
    }

    const feedback = <>
        <FormError error={error} />
        {message && <StatusMessage>{message}</StatusMessage>}
    </>
    return (
        <section className="billing-page">
            <h1 className="page-title">{t("billingpage.subscriptionPaymentsAndRefunds")}</h1>
            {!selectedPayment && feedback}
            <BillingSummary entitlement={currentEntitlement} loading={historyLoading}
                provider={provider} onProvider={setProvider} pending={pending} onPayment={startPayment} />
            <PaymentHistory payments={paymentHistory.data?.items ?? []} page={page}
                size={paymentHistory.data?.size ?? DEFAULT_PAGE_SIZE} totalElements={paymentHistory.data?.totalElements ?? 0}
                loading={historyLoading} loaded={historyLoaded} pending={pending}
                onPage={number => { void refreshPage(number).catch(setError) }}
                onDetail={loadPaymentDetail} onReconcile={reconcilePayment} />
            {selectedPayment && <PaymentDetail payment={selectedPayment} attempt={selectedRefundAttempt}
                pending={pending} storageError={storageError} onClose={closeDetail}
                onRefund={startRefund} onReconcile={reconcilePayment}>
                {feedback}
            </PaymentDetail>}
        </section>
    )
}
