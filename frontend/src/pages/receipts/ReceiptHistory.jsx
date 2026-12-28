import { useEffect, useState } from 'react'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { StatusBadge, StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { AdjustmentForm, RevisionResult } from '../inventory/AdjustmentForm.jsx'
import { EntryHistory, EntryRow, EntryTime } from '../inventory/EntryHistory.jsx'
import { formatAmount, unitLabels } from '../items/itemDisplay.js'

/** 다품목 입고는 대표 품목과 추가 건수를 표시하고 상세에서 전체 행을 구분한다. */
export function ReceiptHistory({ account, items, page, listing, detail, selectedId, onSearch, onPageChange, onSelect, onRetry,
    canCorrect, canCancel, stocks, onCorrectLine, onCancelReceipt, onRefreshDetail, recentRevisionReason }) {
    const itemById = new Map(items.map(item => [String(item.id), item]))
    const [seenItemIds, setSeenItemIds] = useState(() => new Set())

    useEffect(() => {
        // 활성 목록에서 사라진 품목도 이전에 확인한 ID로 계속 검색할 수 있다.
        const ids = [
            ...(listing.result?.items ?? []).flatMap(receipt => receipt.items.map(line => String(line.itemId))),
            ...(detail.result?.items ?? []).map(line => String(line.itemId)),
        ]
        setSeenItemIds(current => ids.every(id => current.has(id)) ? current : new Set([...current, ...ids]))
    }, [listing.result, detail.result])

    const receiptIds = new Map(items.map(item => [String(item.id), item.name]))
    for (const id of seenItemIds) if (!receiptIds.has(id)) receiptIds.set(id, '품목 #' + id)

    return <>
        <EntryHistory title="실입고" page={page} listing={listing} receiptIds={receiptIds} onPage={onPageChange}
            onSearch={onSearch} onRetry={onRetry} columns={['수량', '구분']} empty="조건에 맞는 입고 기록이 없습니다.">
            {listing.result?.items.map(receipt => {
                // 검색 결과에도 입고의 모든 행이 포함된다. 수량과 단위는 조회에 사용한 품목에 맞춘다.
                const line = listing.filteredItemId
                    ? receipt.items.find(row => String(row.itemId) === listing.filteredItemId)
                    : receipt.items[0]
                const itemId = line?.itemId ?? listing.filteredItemId
                const item = itemById.get(String(itemId))
                return <EntryRow key={receipt.id} item={item} itemId={itemId} date={receipt.receivedAt}
                    extra={receipt.items.length - 1} selected={String(receipt.id) === String(selectedId)}
                    onSelect={() => onSelect(receipt.id)}>
                    <td>{formatAmount(line?.effectiveQuantity, item?.baseUnit ?? '')}</td>
                    <td>{receipt.cancelled ? <StatusBadge kind="warning">취소됨</StatusBadge> : '입고'}</td>
                </EntryRow>
            })}
        </EntryHistory>
        {selectedId != null && <ReceiptDetail account={account} key={selectedId} detail={detail} itemById={itemById}
            onClose={() => onSelect()} onRetry={() => onSelect(selectedId)}
            canCorrect={canCorrect} canCancel={canCancel} stocks={stocks} onCorrectLine={onCorrectLine}
            onCancelReceipt={onCancelReceipt} onRefreshDetail={onRefreshDetail} recentRevisionReason={recentRevisionReason} />}
    </>
}

/** 최초·유효 수량을 구분하고, 점원은 정정 권한이 있을 때만 행별 정정을 제공한다. */
function ReceiptDetail({ detail, itemById, onClose, onRetry, canCorrect, canCancel, stocks, onCorrectLine,
    onCancelReceipt, onRefreshDetail, recentRevisionReason, account }) {
    const [busy, setBusy] = useState(false)
    const receipt = detail.result
    const itemName = id => itemById.get(String(id))?.name ?? '품목 #' + id
    return <DetailDialog title="실입고 상세" onClose={onClose} busy={busy} fallbackSelector=".entry-filters summary">
        {detail.loading && <StatusMessage kind="loading">실입고 상세를 불러오는 중입니다.</StatusMessage>}
        {detail.error && <div className="grid gap-3"><FormError error={detail.error} />
            <Button secondary onClick={onRetry}>상세 다시 조회</Button></div>}
        {receipt && <fieldset className="entry-detail" disabled={busy}>
            <div className="flex flex-wrap items-center justify-between gap-2">
                <EntryTime value={receipt.receivedAt} />
                <StatusBadge kind={receipt.cancelled ? 'warning' : 'success'}>{receipt.cancelled ? '취소됨' : '입고'}</StatusBadge>
            </div>
            {receipt.items.map(line => {
                const unit = itemById.get(String(line.itemId))?.baseUnit ?? ''
                return <div className="grid min-w-0 gap-2" key={line.lineId}>
                    <strong>{itemName(line.itemId)}</strong>
                    <dl className="entry-facts">
                        <div><dt>최초 수량</dt><dd>{formatAmount(line.quantity, unit)}</dd></div>
                        <div><dt>유효 수량</dt><dd>{formatAmount(line.effectiveQuantity, unit)}</dd></div>
                    </dl>
                    {!receipt.cancelled && canCorrect && <AdjustmentForm summary={'수량 정정 · ' + itemName(line.itemId)}
                        title="정정 내용 입력" submitLabel="수량 정정 저장" initialQuantity={line.effectiveQuantity}
                        unit={unitLabels[unit]} onSubmit={body => onCorrectLine(receipt.id, line.lineId, body)}
                        onRefresh={() => onRefreshDetail(receipt.id)} onBusyChange={setBusy} account={account} />}
                </div>
            })}
            <RevisionResult title="입고 전체 취소" stocks={stocks} itemById={itemById}
                reason={receipt.cancelled && recentRevisionReason?.receiptId === String(receipt.id)
                    ? recentRevisionReason.reason : undefined} />
            {!receipt.cancelled && canCancel && <AdjustmentForm summary="입고 전체 취소" title="취소 사유 입력"
                submitLabel="입고 취소" warning="이 입고의 유효 수량 전체를 취소합니다. 사유를 입력해 주세요."
                onSubmit={body => onCancelReceipt(receipt.id, body)}
                onRefresh={() => onRefreshDetail(receipt.id)} onBusyChange={setBusy} account={account}/>}
        </fieldset>}
    </DetailDialog>
}
