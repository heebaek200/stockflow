import { useState } from 'react'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { unitLabels, formatAmount } from '../items/itemDisplay.js'
import { deductionInput } from './inventoryEntry.js'
import { AccessErrorNotice, EntitlementNotice } from "../AccessErrorPage.jsx";

/** 상세 재조회에서 사라지는 취소 사유와 변경 응답의 재고를 해당 기록에만 표시한다. */
export function RevisionResult({ reason, title, stocks, itemById }) {
    return <>
        {reason && <aside className="rounded-control bg-canvas p-3" aria-label={title + ' 사유'}>
            <h4 className="font-bold">{title} 사유</h4>
            <p className="mt-1 whitespace-pre-wrap">{reason}</p>
        </aside>}
        {stocks?.length > 0 && <section className="rounded-control bg-highlight p-3 text-accent" aria-label="정정·취소 후 현재고">
            <h4 className="font-bold">현재고</h4>
            <ul>{stocks.map(stock => <li key={stock.itemId}>
                {itemById.get(String(stock.itemId))?.name ?? '품목 #' + stock.itemId}
                {' · '}{formatAmount(stock.quantity, ' ' + (unitLabels[stock.unit] ?? stock.unit))}
            </li>)}</ul>
        </section>}
    </>
}

/** 권한이 있는 정정·취소만 펼쳐 입력하고, 조회나 저장이 실패하면 사유와 입력값을 유지한다. */
export function AdjustmentForm({ title, summary = title, submitLabel = title, initialQuantity, initialAmount,
    includeAmount = false, onSubmit, onRefresh, onBusyChange, unit, warning, account, }) {
    const [quantity, setQuantity] = useState(String(initialQuantity ?? ''))
    const [amount, setAmount] = useState(String(initialAmount ?? ''))
    const [reason, setReason] = useState('')
    const [pending, setPending] = useState(false)
    const [error, setError] = useState()
    const cancellation = initialQuantity === undefined
    const writeDenied = ['ENTITLEMENT_REQUIRED', 'ACCESS_DENIED'].includes(error?.code)

    async function run(refresh) {
        if (pending) return
        setPending(true)
        onBusyChange(true)
        setError(undefined)
        try {
            if (refresh) return await onRefresh()
            const input = cancellation ? {} : deductionInput(quantity, includeAmount ? amount : undefined)
            const saved = await onSubmit({ ...input, reason: reason.trim() })
            setQuantity(String(saved?.effectiveQuantity ?? saved?.quantity ?? quantity))
            setAmount(String(saved?.effectiveAmount ?? saved?.amount ?? amount))
            setReason('')
        } catch (failure) {
            setError(failure)
        } finally {
            setPending(false)
            onBusyChange(false)
        }
    }

    return <details className={cancellation ? 'entry-revision cancel' : 'entry-revision'}>
        <summary>{summary}<Icon name="plus" size={16} /></summary>
        <form onSubmit={event => { event.preventDefault(); void run(false) }}>
            <h4 className="sr-only">{title}</h4>
            {warning && <p className="text-danger">{warning}</p>}
            {!cancellation && <TextField label="정정 후 수량" suffix={unit} name="quantity" type="text" inputMode="numeric"
                pattern="[0-9]*[1-9][0-9]*" required disabled={pending || writeDenied} value={quantity}
                onChange={event => setQuantity(event.target.value)} error={error?.fields?.quantity} />}
            {includeAmount && <TextField label="정정 후 실제 판매 금액" suffix="원" name="amount" type="text"
                inputMode="numeric" pattern="[0-9]+" required disabled={pending || writeDenied} value={amount}
                onChange={event => setAmount(event.target.value)} error={error?.fields?.amount} />}
            <label className="grid gap-1 font-semibold">사유
                <textarea name="reason" required minLength="1" maxLength="255" value={reason}
                    onChange={event => setReason(event.target.value)} aria-invalid={Boolean(error?.fields?.reason)}
                    disabled={pending || writeDenied}
                    className="field font-normal" />
                {error?.fields?.reason && <span className="font-normal text-danger">{error.fields.reason}</span>}
            </label>
            {!writeDenied && <FormError error={error} />}
            {error?.code === 'ENTITLEMENT_REQUIRED' && (
                <EntitlementNotice account={account} error={error} />
            )}
            {error?.code === 'ACCESS_DENIED' && (
                <AccessErrorNotice account={account} error={error} />
            )}
            {error && onRefresh && <Button secondary onClick={() => run(true)}>최신 상태 다시 조회</Button>}
            <Button type="submit" danger={cancellation} disabled={pending || writeDenied || !reason.trim()}>{pending ? '처리 중…' : submitLabel}</Button>
        </form>
    </details>
}
