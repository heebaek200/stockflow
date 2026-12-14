import {useState} from 'react'
import {FormError} from '../../components/forms/FormError.jsx'
import {TextField} from '../../components/forms/TextField.jsx'
import {Button} from '../../components/ui/Button.jsx'

/** 사유를 포함한 정정 또는 취소 요청을 보내고 거절 시 입력을 보존한다. */
export function AdjustmentForm({title, submitLabel = title, initialQuantity, initialAmount, includeAmount = false, onSubmit, onRefresh}) {
    const [quantity, setQuantity] = useState(String(initialQuantity ?? ''))
    const [amount, setAmount] = useState(String(initialAmount ?? ''))
    const [reason, setReason] = useState('')
    const [pending, setPending] = useState(false)
    const [error, setError] = useState()

    async function submit(event) {
        event.preventDefault()
        if (pending) return
        setPending(true)
        setError(undefined)
        try {
            await onSubmit({quantity, amount, reason: reason.trim()})
        } catch (failure) {
            setError(failure)
        } finally {
            setPending(false)
        }
    }

    async function refresh() {
        if (pending || !onRefresh) return
        setPending(true)
        try {
            await onRefresh()
            setError(undefined)
        } catch (failure) {
            setError(failure)
        } finally {
            setPending(false)
        }
    }

    return <form className="grid gap-3 rounded-lg border border-[#dce4dc] p-3" onSubmit={submit}>
        <h4 className="font-semibold">{title}</h4>
        {initialQuantity !== undefined && <TextField label="정정 후 수량" name="quantity" type="number" min="1" step="1"
            required value={quantity} onChange={event => setQuantity(event.target.value)} error={error?.fields?.quantity} disabled={pending} />}
        {includeAmount && <TextField label="정정 후 실제 판매 금액 (원)" name="amount" type="number" min="0" step="1"
            required value={amount} onChange={event => setAmount(event.target.value)} error={error?.fields?.amount} disabled={pending} />}
        <label className="grid gap-1 text-sm font-semibold">사유
            <textarea name="reason" required minLength="1" maxLength="255" value={reason}
                onChange={event => setReason(event.target.value)} disabled={pending}
                aria-invalid={Boolean(error?.fields?.reason)}
                className="w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5 outline-offset-2 focus-visible:outline-2 focus-visible:outline-[#326047] disabled:bg-[#edf1ec]" />
            {error?.fields?.reason && <span className="text-sm font-normal text-[#912f28]">{error.fields.reason}</span>}
        </label>
        <FormError error={error} />
        {error && onRefresh && <Button type="button" secondary disabled={pending} onClick={refresh}>최신 상태 다시 조회</Button>}
        <Button type="submit" disabled={pending}>{pending ? '처리 중…' : submitLabel}</Button>
    </form>
}
