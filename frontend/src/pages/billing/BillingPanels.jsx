import { currentLanguage } from "../../i18n/index.js"
import { localizedDateTimeFormat } from "../../i18n/format.js"
import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { Button } from '../../components/ui/Button.jsx'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusBadge, StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { EntryPager } from '../inventory/EntryHistory.jsx'

const PRICE = 9900
const providerNames = catalog({
    KAKAOPAY: fixed("billingpanels.kakaopay"),
    TOSS_PAY: fixed("billingpanels.tossPay"),
})

function formatDateTime(value) {
    if (!value) return t("billingpanels.none")

    return localizedDateTimeFormat({
        timeZone: 'Asia/Seoul',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
        hourCycle: 'h23',
    }).format(new Date(value))
}

/** 결제사 반환값 대신 서버의 상태와 실패 코드로 표시 문구를 정한다. */
export function getPaymentStatus(status, failureCode) {
    if (status === 'APPROVED') return t("billingpanels.approved")
    if (status === 'PENDING') return t("billingpanels.checkingResult")

    if (failureCode === 'PAYMENT_CANCELLED') return t("billingpanels.canceledByUser")
    if (failureCode === 'PAYMENT_DECLINED') return t("billingpanels.paymentFailed")
    if (status === 'FAILED') return t("billingpanels.failed")

    return status || t("billingpanels.unableToVerifyStatus")
}

function getEntitlementState(state) {
    if (state === 'ACTIVE') return t("billingpanels.inUse")
    if (state === 'INACTIVE') return t("accountsummary.expired")
    if (state === 'NOT_PURCHASED') return t("billingpanels.noPurchaseHistory")
    return t("billingpanels.checking")
}

function getRefundStatus(status, attemptMode) {
    if (status === 'SUCCEEDED') return t("billingpanels.refunded")
    if (status === 'FAILED') return t("billingpanels.refundFailed")
    if (attemptMode === 'recheck') return t("billingpanels.refundVerificationNeeded")
    if (attemptMode === 'retry') return t("billingpanels.waitingToRetryAfterOtherProcessing")
    return t("billingpanels.noConfirmedRefundHistory")
}

function formatAmount(amount) {
    return t("billingpanels.krw", { v0: Number(amount ?? 0).toLocaleString(currentLanguage()) })
}

/** 승인과 환불은 별도 결과이므로 한쪽이 다른 쪽을 덮어쓰지 않는다. */
function PaymentStatus({ payment }) {
    const kind = payment.status === 'APPROVED' ? 'success' : payment.status === 'FAILED' ? 'error' : 'warning'
    return <StatusBadge kind={kind}>{getPaymentStatus(payment.status, payment.failureCode)}</StatusBadge>
}

/** 현재 이용권과 다음 구매 조건을 나란히 비교한다. 결제 수단은 하나만 선택할 수 있다. */
export function BillingSummary({ entitlement, loading, provider, onProvider, pending, onPayment }) {
    const active = entitlement?.state === 'ACTIVE'
    return <div className="billing-summary">
        <EntryCard heading={t("billingpanels.currentSubscription")} icon="calendar">
            {entitlement ? <>
                <div className="billing-value">
                    <strong>{getEntitlementState(entitlement.state)}</strong>
                    <span className={active ? 'bg-highlight text-accent' : 'bg-canvas text-muted'}>
                        <Icon name={active ? 'check' : 'calendar'} size={20} />
                    </span>
                </div>
                <dl className="billing-facts">
                    <div><dt>{t("billingpanels.finalExpirationTime")}</dt><dd>{formatDateTime(entitlement.finalExpiresAt)}</dd></div>
                </dl>
                <p className="billing-hint">{active
                    ? t("billingpanels.additionalSubscriptionsStartAfterTheCurrentPeriodEnds")
                    : t("billingpanels.yourSubscriptionStartsWhenPaymentIsApproved")}</p>
            </> : loading ? <StatusMessage kind="loading">{t("billingpanels.checkingSubscription")}</StatusMessage>
                : <StatusMessage error>{t("billingpanels.unableToLoadSubscriptionInformation")}</StatusMessage>}
        </EntryCard>
        <EntryCard heading={t("billingpanels.thirtyDaySubscription")} icon="wallet" tools={<strong className="billing-price">{formatAmount(PRICE)}</strong>}>
            <fieldset disabled={pending}>
                <legend className="mb-2 text-sm font-semibold">{t("billingpanels.testPaymentProvider")}</legend>
                <div className="billing-methods">
                    {Object.entries(providerNames).map(([value, name]) => <label key={value}>
                        <input type="radio" name="provider" value={value} checked={provider === value}
                            onChange={() => onProvider(value)} />{name}
                    </label>)}
                </div>
            </fieldset>
            <Button disabled={pending} onClick={onPayment}>
                <Icon name="wallet" size={16} />{pending ? t("billingpanels.processing") : t("billingpanels.testPayment")}
            </Button>
        </EntryCard>
    </div>
}

/** 기간은 승인과 별개로 서버가 반환한 이용권이 있을 때만 표시한다. */
function PaymentRow({ payment, pending, onDetail, onReconcile }) {
    const { paymentId, provider, amount, entitlement, refundStatus } = payment
    return <tr>
        <th scope="row" id={'payment-' + paymentId}>
            <strong>{providerNames[provider] ?? provider}</strong>
            <span className="block text-xs font-normal text-muted">#{paymentId}</span>
        </th>
        <td className="billing-amount">{formatAmount(amount)}</td>
        <td className="billing-status">
            <div className="flex flex-wrap items-center gap-1.5">
                <PaymentStatus payment={payment} />
                {refundStatus && <StatusBadge kind={refundStatus === 'SUCCEEDED' ? 'info' : 'error'}>
                    {getRefundStatus(refundStatus)}
                </StatusBadge>}
                {payment.status === 'PENDING' &&
                    <Button secondary disabled={pending} aria-label={t("billingpanels.paymentRecheckTheSameResult", { v0: paymentId })}
                        onClick={() => onReconcile(paymentId)}>{t("billingpanels.recheckResult")}</Button>}
            </div>
        </td>
        <td className="billing-period">
            <span>{t("billingpanels.subscriptionPeriod")}</span>
            {entitlement ? <div>
                <time dateTime={entitlement.startsAt}>{formatDateTime(entitlement.startsAt)}</time>
                {' ~ '}<time dateTime={entitlement.expiresAt}>{formatDateTime(entitlement.expiresAt)}</time>
            </div> : t("billingpanels.notGranted")}
        </td>
        <td className="billing-open">
            <Button secondary id={'payment-open-' + paymentId} disabled={pending} aria-haspopup="dialog"
                aria-describedby={'payment-' + paymentId} onClick={() => onDetail(paymentId)}>{t("billingpanels.viewDetails")}<Icon name="right" size={14} />
            </Button>
        </td>
    </tr>
}

/** 같은 목록을 좁은 화면에서는 결제별로 묶고 미확정 결제의 재확인 경로를 유지한다. */
export function PaymentHistory({ payments, page, size, totalElements, loading, loaded, pending, onPage, onDetail, onReconcile }) {
    return <EntryCard heading={t("billingpanels.paymentHistory")} icon="receipt" className="billing-history" tools={<>
        {loaded && <span className="billing-count">{t("billingpanels.total") + " "}{BigInt(totalElements).toLocaleString(currentLanguage())}{t("headernotifications.items")}</span>}
        <Button secondary disabled={pending || loading} onClick={() => onPage(page)}>
            <Icon name="refresh" size={15} />{t("billingpanels.refresh")}</Button>
    </>}>
        {loading ? <StatusMessage kind="loading">{t("billingpanels.loadingPaymentHistory")}</StatusMessage>
            : !loaded ? <StatusMessage error>{t("billingpanels.unableToLoadPaymentHistoryPleaseTryAgain")}</StatusMessage>
                : !payments.length ? <StatusMessage kind="empty">{t("billingpanels.noPaymentHistory")}</StatusMessage>
                    : <>
                        {payments.some(payment => payment.status === 'PENDING') &&
                            <StatusMessage warning>{t("billingpanels.aPaymentIsProcessingRecheckItsResultBeforeStarting")}</StatusMessage>}
                        <table className="billing-table" aria-label={t("billingpanels.paymentHistory")}>
                            <thead><tr>
                                <th scope="col">{t("billingpanels.providerNumber")}</th>
                                <th scope="col" className="text-right">{t("billingpanels.amount")}</th>
                                <th scope="col">{t("billingpanels.paymentAndRefundStatus")}</th>
                                <th scope="col">{t("billingpanels.subscriptionPeriod")}</th>
                                <th scope="col"><span className="sr-only">{t("billingpanels.details")}</span></th>
                            </tr></thead>
                            <tbody>{payments.map(payment => <PaymentRow key={payment.paymentId} payment={payment}
                                pending={pending} onDetail={onDetail} onReconcile={onReconcile} />)}</tbody>
                        </table>
                    </>}
        {loaded && <EntryPager label={t("billingpanels.paymentHistoryPage")} page={page} result={{ size, totalElements }} showPageCount
            pending={pending || loading} onPage={onPage} />}
    </EntryCard>
}

/** 확인 직전에 선택한 결제와 전액 환불 금액을 다시 보여 준다. */
export function RefundConfirmation({ payment }) {
    return <>
        <strong>#{payment.paymentId} · {providerNames[payment.provider] ?? payment.provider} · {formatAmount(payment.amount)}</strong>
        <span className="mt-3 block">{t("billingpanels.refundThisPaymentInFullARefundRequestWill")}</span>
    </>
}

/** 서버가 허용한 신규 환불과 저장된 미확정 요청의 재확인을 구분한다. */
export function PaymentDetail({ payment, attempt, storageError, pending, onClose, onRefund, onReconcile, children }) {
    const { paymentId, provider, amount, entitlement, refundStatus, refundable } = payment
    const refundAction = !attempt?.requestKey ? t("billingpanels.requestFullRefund")
        : attempt.mode === 'retry' ? t("billingpanels.retrySameRequest") : t("billingpanels.recheckSameRefundResult")
    return <DetailDialog title={t("billingpanels.paymentDetails")} icon={<Icon name="receipt" />} busy={pending}
        fallbackSelector={'#payment-open-' + paymentId} onClose={onClose}>
        <div className="billing-detail">
            <div className="billing-receipt">
                <span>{providerNames[provider] ?? provider} · #{paymentId}</span>
                <strong>{formatAmount(amount)}</strong>
                <PaymentStatus payment={payment} />
            </div>
            <dl className="billing-facts">
                {entitlement ? <>
                    <div><dt>{t("billingpanels.subscriptionAcquired")}</dt><dd>{formatDateTime(entitlement.acquiredAt)}</dd></div>
                    <div><dt>{t("billingpanels.starts")}</dt><dd>{formatDateTime(entitlement.startsAt)}</dd></div>
                    <div><dt>{t("billingpanels.expires")}</dt><dd>{formatDateTime(entitlement.expiresAt)}</dd></div>
                </> : <div><dt>{t("accountsummary.subscription")}</dt><dd>{t("billingpanels.notGranted")}</dd></div>}
                <div><dt>{t("billingpanels.refundStatus")}</dt><dd>{getRefundStatus(refundStatus, attempt?.mode)}</dd></div>
                <div><dt>{t("billingpanels.newRefundEligibility")}</dt><dd>{refundable ? t("billingpanels.eligible") : t("billingpanels.notEligible")}</dd></div>
            </dl>
            {attempt?.mode === 'recheck' && <StatusMessage warning>{t("billingpanels.useTheSavedRequestKeyToRecheckTheSame")}</StatusMessage>}
            {attempt?.mode === 'retry' && <StatusMessage warning>{t("billingpanels.anotherPaymentOrRefundIsProcessingRetryTheSame")}</StatusMessage>}
            {storageError && <StatusMessage error>{t("billingpanels.browserStorageIsUnavailableSoThePreviousRefundRequest")}</StatusMessage>}
            {payment.status === 'APPROVED' && refundStatus !== 'SUCCEEDED' && <p className="billing-hint">{t("billingpanels.fullRefundsAreAvailableForTheLatestUnrefundedSubscription")}</p>}
            {children}
            {payment.status === 'PENDING' && <Button disabled={pending} onClick={() => onReconcile(paymentId)}>{t("billingpanels.recheckSamePaymentResult")}</Button>}
            {!storageError && (refundable || attempt?.requestKey) &&
                <Button danger={!attempt?.requestKey} disabled={pending} onClick={onRefund}>
                    {pending ? t("billingpanels.processing") : refundAction}
                </Button>}
        </div>
    </DetailDialog>
}
