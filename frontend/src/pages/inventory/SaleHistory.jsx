import { useState } from 'react'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { StatusBadge, StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { formatAmount, unitLabels } from '../items/itemDisplay.js'
import { EntryHistory, EntryRow, EntryTime } from './EntryHistory.jsx'
import { AdjustmentForm, RevisionResult } from './AdjustmentForm.jsx'

/** 점주의 판매 목록에서 시각, 현재 유효 수량과 실제 매출을 함께 확인한다. */
export function SaleHistory({ items, selectedId, onSelect, detail, ...history }) {
    const itemById = new Map(items.map(item => [String(item.id), item]))
    return <>
        <EntryHistory {...history} title="판매" items={items} columns={['유효 수량', '실제 매출']}
            empty="조건에 맞는 판매 이력이 없습니다.">
            {history.listing.result?.items.map(sale => {
                const item = itemById.get(String(sale.itemId))
                return <EntryRow key={sale.id} item={item} itemId={sale.itemId} date={sale.soldAt}
                    selected={String(sale.id) === selectedId} onSelect={() => onSelect(String(sale.id))}>
                    <td>{formatAmount(sale.effectiveQuantity, item?.baseUnit ?? '')}</td>
                    <td>{sale.cancelled ? <StatusBadge kind="warning">취소됨</StatusBadge> : formatAmount(sale.effectiveAmount, '원')}</td>
                </EntryRow>
            })}
        </EntryHistory>
        {selectedId && <SaleDetail key={selectedId} id={selectedId} itemById={itemById} {...detail} />}
    </>
}

/** 판매 원본과 유효 값을 비교하고, 이용권이 유효한 점주에게만 변경 동작을 노출한다. */
function SaleDetail({ id, itemById, state, canMutate, stocks, cancellation, onClose, onRetry, onCorrect, onCancel, onRefresh, account }) {
    const [busy, setBusy] = useState(false)
    const sale = state.result
    const item = itemById.get(String(sale?.itemId))
    const unit = item?.baseUnit ?? ''
    return <DetailDialog title={'판매 상세 #' + id} busy={busy} onClose={onClose} fallbackSelector=".entry-filters summary">
        {state.pending && <StatusMessage kind="loading">판매 상세를 불러오는 중입니다.</StatusMessage>}
        {state.error && <div className="grid gap-3"><FormError error={state.error} />
            <Button secondary onClick={onRetry}>상세 다시 조회</Button></div>}
        {sale && <fieldset className="entry-detail" disabled={busy}>
            <div className="flex flex-wrap items-center justify-between gap-2">
                <strong>{item?.name ?? '품목 #' + sale.itemId}</strong>
                <StatusBadge kind={sale.cancelled ? 'warning' : 'success'}>{sale.cancelled ? '취소됨' : '유효'}</StatusBadge>
            </div>
            <EntryTime value={sale.soldAt} />
            <dl className="entry-facts">
                <div><dt>최초 수량</dt><dd>{formatAmount(sale.quantity, unit)}</dd></div>
                <div><dt>최초 금액</dt><dd>{formatAmount(sale.amount, '원')}</dd></div>
                <div><dt>유효 수량</dt><dd>{formatAmount(sale.effectiveQuantity, unit)}</dd></div>
                <div><dt>유효 금액</dt><dd>{formatAmount(sale.effectiveAmount, '원')}</dd></div>
            </dl>
            <RevisionResult title="판매 취소" stocks={stocks} itemById={itemById}
                reason={sale.cancelled && cancellation?.saleId === id ? cancellation.reason : undefined} />
            {canMutate && !sale.cancelled && <>
                <AdjustmentForm title="판매 정정" initialQuantity={sale.effectiveQuantity} unit={unitLabels[unit]}
                    initialAmount={sale.effectiveAmount} includeAmount onSubmit={onCorrect}
                    onRefresh={onRefresh} onBusyChange={setBusy} account={account}/>
                <AdjustmentForm title="판매 취소" warning="판매를 취소하면 재고와 매출에 반영됩니다."
                    onSubmit={onCancel} onRefresh={onRefresh} onBusyChange={setBusy} account={account}/>
            </>}
        </fieldset>}
    </DetailDialog>
}
