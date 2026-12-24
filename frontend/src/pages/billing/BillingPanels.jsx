import { Button } from '../../components/ui/Button.jsx'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusBadge, StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { EntryPager } from '../inventory/EntryHistory.jsx'

const PRICE = 9900
const providerNames = {
    KAKAOPAY: '카카오페이',
    TOSS_PAY: '토스페이',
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

/** 결제사 반환값 대신 서버의 상태와 실패 코드로 표시 문구를 정한다. */
export function getPaymentStatus(status, failureCode) {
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

/** 승인과 환불은 별도 결과이므로 한쪽이 다른 쪽을 덮어쓰지 않는다. */
function PaymentStatus({ payment }) {
    const kind = payment.status === 'APPROVED' ? 'success' : payment.status === 'FAILED' ? 'error' : 'warning'
    return <StatusBadge kind={kind}>{getPaymentStatus(payment.status, payment.failureCode)}</StatusBadge>
}

/** 현재 이용권과 다음 구매 조건을 나란히 비교한다. 결제 수단은 하나만 선택할 수 있다. */
export function BillingSummary({ entitlement, loading, provider, onProvider, pending, onPayment }) {
    const active = entitlement?.state === 'ACTIVE'
    return <div className="billing-summary">
        <EntryCard heading="현재 이용권" icon="calendar">
            {entitlement ? <>
                <div className="billing-value">
                    <strong>{getEntitlementState(entitlement.state)}</strong>
                    <span className={active ? 'bg-highlight text-accent' : 'bg-canvas text-muted'}>
                        <Icon name={active ? 'check' : 'calendar'} size={20} />
                    </span>
                </div>
                <dl className="billing-facts">
                    <div><dt>최종 만료 시각</dt><dd>{formatDateTime(entitlement.finalExpiresAt)}</dd></div>
                </dl>
                <p className="billing-hint">{active
                    ? '추가 결제한 이용권은 현재 이용 기간이 끝난 뒤부터 적용됩니다.'
                    : '결제가 승인되면 이용권이 적용됩니다.'}</p>
            </> : loading ? <StatusMessage kind="loading">이용권을 확인하는 중입니다.</StatusMessage>
                : <StatusMessage error>이용권 정보를 불러오지 못했습니다.</StatusMessage>}
        </EntryCard>
        <EntryCard heading="30일 이용권" icon="wallet" tools={<strong className="billing-price">{formatAmount(PRICE)}</strong>}>
            <fieldset disabled={pending}>
                <legend className="mb-2 text-sm font-semibold">테스트 결제사</legend>
                <div className="billing-methods">
                    {Object.entries(providerNames).map(([value, name]) => <label key={value}>
                        <input type="radio" name="provider" value={value} checked={provider === value}
                            onChange={() => onProvider(value)} />{name}
                    </label>)}
                </div>
            </fieldset>
            <Button disabled={pending} onClick={onPayment}>
                <Icon name="wallet" size={16} />{pending ? '처리 중…' : '테스트 결제'}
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
                {refundStatus === 'SUCCEEDED'
                    ? <StatusBadge kind="info">{getRefundStatus(refundStatus)}</StatusBadge>
                    : <>
                        <PaymentStatus payment={payment} />
                        {refundStatus && <StatusBadge kind="error">{getRefundStatus(refundStatus)}</StatusBadge>}
                    </>}
                {payment.status === 'PENDING' &&
                    <Button secondary disabled={pending} aria-label={`결제 ${paymentId} 같은 결제 결과 다시 확인`}
                        onClick={() => onReconcile(paymentId)}>결과 다시 확인</Button>}
            </div>
        </td>
        <td className="billing-period">
            <span>이용권 기간</span>
            {entitlement ? <div>
                <time dateTime={entitlement.startsAt}>{formatDateTime(entitlement.startsAt)}</time>
                {' ~ '}<time dateTime={entitlement.expiresAt}>{formatDateTime(entitlement.expiresAt)}</time>
            </div> : '미부여'}
        </td>
        <td className="billing-open">
            <Button secondary id={'payment-open-' + paymentId} disabled={pending} aria-haspopup="dialog"
                aria-describedby={'payment-' + paymentId} onClick={() => onDetail(paymentId)}>
                상세 보기<Icon name="right" size={14} />
            </Button>
        </td>
    </tr>
}

/** 같은 목록을 좁은 화면에서는 결제별로 묶고 미확정 결제의 재확인 경로를 유지한다. */
export function PaymentHistory({ payments, page, size, totalElements, loading, loaded, pending, onPage, onDetail, onReconcile }) {
    return <EntryCard heading="결제 내역" icon="receipt" className="billing-history" tools={<>
        {loaded && <span className="billing-count">총 {BigInt(totalElements).toLocaleString('ko-KR')}건</span>}
        <Button secondary disabled={pending || loading} onClick={() => onPage(page)}>
            <Icon name="refresh" size={15} />새로고침
        </Button>
    </>}>
        {loading ? <StatusMessage kind="loading">결제 내역을 불러오는 중입니다.</StatusMessage>
            : !loaded ? <StatusMessage error>결제 내역을 불러오지 못했습니다. 다시 시도해 주세요.</StatusMessage>
                : !payments.length ? <StatusMessage kind="empty">결제 내역이 없습니다.</StatusMessage>
                    : <>
                        {payments.some(payment => payment.status === 'PENDING') &&
                            <StatusMessage warning>처리 중인 결제가 있습니다. 새 결제를 시작하기 전에 해당 결제의 결과를 다시 확인하세요.</StatusMessage>}
                        <table className="billing-table" aria-label="결제 내역">
                            <thead><tr>
                                <th scope="col">결제사 · 번호</th>
                                <th scope="col" className="text-right">금액</th>
                                <th scope="col">결제·환불 상태</th>
                                <th scope="col">이용권 기간</th>
                                <th scope="col"><span className="sr-only">상세</span></th>
                            </tr></thead>
                            <tbody>{payments.map(payment => <PaymentRow key={payment.paymentId} payment={payment}
                                pending={pending} onDetail={onDetail} onReconcile={onReconcile} />)}</tbody>
                        </table>
                    </>}
        {loaded && <EntryPager label="결제 내역 페이지" page={page} result={{ size, totalElements }} showPageCount
            pending={pending || loading} onPage={onPage} />}
    </EntryCard>
}

/** 확인 직전에 선택한 결제와 전액 환불 금액을 다시 보여 준다. */
export function RefundConfirmation({ payment }) {
    return <>
        <strong>#{payment.paymentId} · {providerNames[payment.provider] ?? payment.provider} · {formatAmount(payment.amount)}</strong>
        <span className="mt-3 block">이 결제를 전액 환불할까요? 테스트 결제사의 환불 요청이 전송됩니다.</span>
    </>
}

/** 서버가 허용한 신규 환불과 저장된 미확정 요청의 재확인을 구분한다. */
export function PaymentDetail({ payment, attempt, storageError, pending, onClose, onRefund, onReconcile, children }) {
    const { paymentId, provider, amount, entitlement, refundStatus, refundable } = payment
    const refundAction = !attempt?.requestKey ? '전액 환불 요청'
        : attempt.mode === 'retry' ? '같은 요청으로 다시 시도' : '같은 환불 결과 다시 확인'
    return <DetailDialog title="결제 상세" icon={<Icon name="receipt" />} busy={pending}
        fallbackSelector={'#payment-open-' + paymentId} onClose={onClose}>
        <div className="billing-detail">
            <div className="billing-receipt">
                <span>{providerNames[provider] ?? provider} · #{paymentId}</span>
                <strong>{formatAmount(amount)}</strong>
                <PaymentStatus payment={payment} />
            </div>
            <dl className="billing-facts">
                {entitlement ? <>
                    <div><dt>이용권 획득</dt><dd>{formatDateTime(entitlement.acquiredAt)}</dd></div>
                    <div><dt>적용 시작</dt><dd>{formatDateTime(entitlement.startsAt)}</dd></div>
                    <div><dt>적용 만료</dt><dd>{formatDateTime(entitlement.expiresAt)}</dd></div>
                </> : <div><dt>이용권</dt><dd>미부여</dd></div>}
                <div><dt>환불 상태</dt><dd>{getRefundStatus(refundStatus, attempt?.mode)}</dd></div>
                <div><dt>새 환불 요청 자격</dt><dd>{refundable ? '가능' : '불가'}</dd></div>
            </dl>
            {attempt?.mode === 'recheck' && <StatusMessage warning>
                저장된 요청 키로 같은 환불 결과를 다시 확인할 수 있습니다. 환불 완료 여부는 서버에서 확인합니다.
            </StatusMessage>}
            {attempt?.mode === 'retry' && <StatusMessage warning>
                다른 결제 또는 환불이 처리 중입니다. 처리가 끝난 뒤 같은 요청으로 다시 시도하세요.
            </StatusMessage>}
            {storageError && <StatusMessage error>브라우저 저장소를 사용할 수 없어 이전 환불 요청을 확인할 수 없습니다. 저장소를 허용한 후 다시 열어 주세요.</StatusMessage>}
            {payment.status === 'APPROVED' && refundStatus !== 'SUCCEEDED' && <p className="billing-hint">
                획득 후 24시간 이내인 최신 미환불 이용권부터 전액 환불할 수 있습니다. 요청 시 서버에서 자격을 다시 확인합니다.
            </p>}
            {children}
            {payment.status === 'PENDING' && <Button disabled={pending} onClick={() => onReconcile(paymentId)}>
                같은 결제 결과 다시 확인
            </Button>}
            {!storageError && (refundable || attempt?.requestKey) &&
                <Button danger={!attempt?.requestKey} disabled={pending} onClick={onRefund}>
                    {pending ? '처리 중…' : refundAction}
                </Button>}
        </div>
    </DetailDialog>
}
