import { t } from '../../i18n/index.js'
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
        <EntryHistory {...history} title={t("layoutnavigation.sales")} items={items} columns={[t("salehistory.effectiveQuantity"), t("salehistory.actualRevenue")]}
            empty={t("salehistory.noSalesRecordsMatchTheCriteria")}>
            {history.listing.result?.items.map(sale => {
                const item = itemById.get(String(sale.itemId))
                return <EntryRow key={sale.id} item={item} itemId={sale.itemId} date={sale.soldAt}
                    selected={String(sale.id) === selectedId} onSelect={() => onSelect(String(sale.id))}>
                    <td>{formatAmount(sale.effectiveQuantity, item?.baseUnit ?? '')}</td>
                    <td>{sale.cancelled ? <StatusBadge kind="warning">{t("salehistory.canceled")}</StatusBadge> : formatAmount(sale.effectiveAmount, t("paymentsmoketest.krw"))}</td>
                </EntryRow>
            })}
        </EntryHistory>
        {selectedId && <SaleDetail key={selectedId} id={selectedId} itemById={itemById} {...detail} />}
    </>
}

/** 판매 원본과 유효 값을 비교하고, 이용권이 유효한 점주에게만 변경 동작을 노출한다. */
function SaleDetail({ id, itemById, state, canMutate, stocks, cancellation, onClose, onRetry, onCorrect, onCancel, onRefresh }) {
    const [busy, setBusy] = useState(false)
    const sale = state.result
    const item = itemById.get(String(sale?.itemId))
    const unit = item?.baseUnit ?? ''
    return <DetailDialog title={t("salehistory.saleDetails") + id} busy={busy} onClose={onClose} fallbackSelector=".entry-filters summary">
        {state.pending && <StatusMessage kind="loading">{t("salehistory.loadingSaleDetails")}</StatusMessage>}
        {state.error && <div className="grid gap-3"><FormError error={state.error} />
            <Button secondary onClick={onRetry}>{t("salehistory.reloadDetails")}</Button></div>}
        {sale && <fieldset className="entry-detail" disabled={busy}>
            <div className="flex flex-wrap items-center justify-between gap-2">
                <strong>{item?.name ?? t("adjustmentform.item") + sale.itemId}</strong>
                <StatusBadge kind={sale.cancelled ? 'warning' : 'success'}>{sale.cancelled ? t("salehistory.canceled") : t("salehistory.valid")}</StatusBadge>
            </div>
            <EntryTime value={sale.soldAt} />
            <dl className="entry-facts">
                <div><dt>{t("salehistory.originalQuantity")}</dt><dd>{formatAmount(sale.quantity, unit)}</dd></div>
                <div><dt>{t("salehistory.originalAmount")}</dt><dd>{formatAmount(sale.amount, t("paymentsmoketest.krw"))}</dd></div>
                <div><dt>{t("salehistory.effectiveQuantity")}</dt><dd>{formatAmount(sale.effectiveQuantity, unit)}</dd></div>
                <div><dt>{t("salehistory.effectiveAmount")}</dt><dd>{formatAmount(sale.effectiveAmount, t("paymentsmoketest.krw"))}</dd></div>
            </dl>
            <RevisionResult title={t("salehistory.cancelSale")} stocks={stocks} itemById={itemById}
                reason={sale.cancelled && cancellation?.saleId === id ? cancellation.reason : undefined} />
            {canMutate && !sale.cancelled && <>
                <AdjustmentForm title={t("salehistory.correctSale")} initialQuantity={sale.effectiveQuantity} unit={unitLabels[unit]}
                    initialAmount={sale.effectiveAmount} includeAmount onSubmit={onCorrect}
                    onRefresh={onRefresh} onBusyChange={setBusy} />
                <AdjustmentForm title={t("salehistory.cancelSale")} warning={t("salehistory.cancelingTheSaleAffectsStockAndRevenue")}
                    onSubmit={onCancel} onRefresh={onRefresh} onBusyChange={setBusy} />
            </>}
        </fieldset>}
    </DetailDialog>
}
