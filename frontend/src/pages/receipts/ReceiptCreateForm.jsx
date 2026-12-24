import {useId, useRef, useState} from 'react'
import {checkReceiptQuantity} from '../../api/receiptApi.js'
import {captureRequestScope} from '../../auth/requestScope.js'
import {StockHint} from '../inventory/StockHint.jsx'
import {FormError} from '../../components/forms/FormError.jsx'
import {TextField} from '../../components/forms/TextField.jsx'
import {Button} from '../../components/ui/Button.jsx'
import {StatusMessage} from '../../components/ui/StatusMessage.jsx'
import {useRequestState} from '../../hooks/useRequestState.js'
import {Icon} from '../../components/ui/Icon.jsx'
import {formatAmount, unitLabels} from '../items/itemDisplay.js'
import {EntryActions, useConfirmEntry} from '../inventory/EntryLayout.jsx'
import {validateReceiptForm} from './receiptForm.js'

/** 다품목 입고를 한 요청으로 제출하고, 저장 실패 시 입력과 행별 오류를 유지한다. */
export function ReceiptCreateForm({
    storeId, items, onSave, onReadError, onWriteDenied, retryError, onClearRetryError, outcomeUnknown = false, initialBody,
    stockRefreshToken = 0, disabled = false,
}) {
    const [receivedAt, setReceivedAt] = useState(() => initialBody?.receivedAt.slice(0, 16) ?? '')
    const [lines, setLines] = useState(() => initialBody?.items.map((line, key) => ({...line, key})) ?? [emptyLine(0)])
    const nextKey = useRef(lines.length)
    const save = useRequestState()
    const confirm = useConfirmEntry(storeId)
    const error = retryError ?? save.error
    const fields = error?.fields

    /** 입력을 바꾸면 이전 제출과 재확인의 오류를 함께 지운다. */
    function clearErrors() {
        save.clearError()
        onClearRetryError?.()
    }

    function changeLine(key, field, value) {
        setLines(current => current.map(line => line.key === key ? {...line, [field]: value} : line))
        clearErrors()
    }

    function addLine() {
        const line = emptyLine(nextKey.current++)
        setLines(current => [...current, line])
        clearErrors()
    }

    function removeLine(key) {
        setLines(current => current.filter(line => line.key !== key))
        // 행이 빠지면 서버의 배열 인덱스와 이전 오류의 위치가 달라진다.
        clearErrors()
    }

    function reset() {
        setReceivedAt('')
        setLines([emptyLine(nextKey.current++)])
        clearErrors()
    }

    async function submit(event) {
        event.preventDefault()
        if (disabled || save.pending || outcomeUnknown) return

        onClearRetryError?.()
        const body = save.validate(() => validateReceiptForm({receivedAt, items: lines}))
        if (!body) return
        const isCurrent = captureRequestScope()

        return save.run(async () => {
            let warnings = []
            let unavailable = false

            try {
                const result = await checkReceiptQuantity(storeId, body)
                warnings = result.warnings
            } catch (error) {
                if (!isCurrent() || error?.code === 'REQUEST_ABORTED') return

                if (error?.status === 0 || error?.status >= 500
                    || error?.code === 'INVALID_RESPONSE') {
                    unavailable = true
                } else {
                    if (['ENTITLEMENT_REQUIRED', 'ACCESS_DENIED'].includes(error?.code)) {
                        onWriteDenied?.(error)
                    }
                    await onReadError?.(error)
                    throw error
                }
            }

            if (!isCurrent()) return

            const summary = body.items.map(line => {
                const item = items.find(row => String(row.id) === line.itemId)
                return [item?.name ?? '품목 #' + line.itemId,
                    formatAmount(line.quantity, item?.baseUnit ?? '')]
            })

            const warningLines = warnings.map(warning => {
                const id = String(warning.itemId)
                const item = items.find(row => String(row.id) === id)
                const line = body.items.find(row => row.itemId === id)
                const unit = unitLabels[item?.baseUnit] ?? ''
                const median = Number(warning.medianQuantity).toLocaleString('ko-KR', {
                    maximumFractionDigits: 1,
                })

                return [
                    item?.name ?? '품목 #' + id,
                    `평소 입고량 ${median}${unit} · 현재 입력량 ${formatAmount(line.quantity, item?.baseUnit ?? '')} · 평소 대비 ${warning.multiple}배`,
                ]
            })

            const options = warnings.length > 0 ? {
                warning: '평소보다 많은 수량이 입력되었습니다.',
                cancelLabel: '수량 수정',
                confirmLabel: '그대로 입고',
            } : unavailable ? {
                warning: '평소 입고량을 비교할 수 없습니다. 입력한 수량을 확인해 주세요.',
            } : {}

            const accepted = await confirm('실입고', [
                ['입고 시각 (한국 시간)', receivedAt.replace('T', ' ')],
                ...(warnings.length > 0 ? warningLines : summary),
            ], options)

            if (!accepted || !isCurrent()) return

            await onSave(body)
            // 거절 또는 응답 유실 시에는 같은 요청을 확인할 수 있게 원래 행을 보존한다.
            reset()
        })
    }

    return (
        <form className="entry-form" onSubmit={submit}>
            {items.length === 0 && <StatusMessage kind="empty">입고할 활성 품목이 없습니다.</StatusMessage>}
            <fieldset disabled={disabled || save.pending || outcomeUnknown || items.length === 0} className="entry-form">
                <TextField label="입고 시각 (한국 시간)" name="receivedAt"
                    type="datetime-local" step={60} required value={receivedAt} error={fields?.receivedAt}
                    onChange={event => { setReceivedAt(event.target.value); clearErrors() }} />

                {lines.map(({key, itemId, quantity}, index) => {
                    const field = `items[${index}]`
                    const selected = items.find(item => String(item.id) === itemId)
                    return <fieldset key={key} className="receipt-line">
                        <legend className="sr-only">입고 품목 {index + 1}</legend>
                        <ReceiptItemSelect label={`품목 ${index + 1}`} name={`${field}.itemId`}
                            items={items} required value={itemId} error={fields?.[`${field}.itemId`]}
                            onChange={event => changeLine(key, 'itemId', event.target.value)} />
                        <TextField label={selected ? `수량 (${unitLabels[selected.baseUnit]})` : '수량'}
                            name={`${field}.quantity`} type="text" inputMode="numeric" pattern="[0-9]+" required
                            value={quantity} error={fields?.[`${field}.quantity`]}
                            onChange={event => changeLine(key, 'quantity', event.target.value)} />
                        <Button secondary disabled={lines.length === 1} onClick={() => removeLine(key)}>
                            <Icon name="close" size={16} /><span className="sr-only">품목 {index + 1} 제거</span>
                        </Button>
                        {itemId && <div className="line-stock">
                            <StockHint key={itemId} storeId={storeId} itemId={itemId} onReadError={onReadError}
                                refreshToken={stockRefreshToken} />
                        </div>}
                    </fieldset>
                })}
                <div>
                    <Button secondary className="w-full" onClick={addLine}><Icon name="plus" size={16} />품목 추가</Button>
                    <p className="entry-hint">실제로 받은 품목만 입력하세요. 한 건에 같은 품목은 한 번만 선택할 수 있습니다.</p>
                </div>
                {!outcomeUnknown && !['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(error?.code) && <FormError error={error} />}
                {fields?.items && <StatusMessage error>{fields.items}</StatusMessage>}
                <EntryActions title="실입고" pending={save.pending} onReset={reset} disabled={disabled} />
            </fieldset>
        </form>
    )
}

/** 실입고 품목 이름과 기준 단위를 표시하고 행별 오류를 해당 선택란에 연결한다. */
export function ReceiptItemSelect({label, name, items, value, onChange, error, required = false}) {
    const id = useId()

    return (
        <div className="space-y-1">
            <label htmlFor={id} className="block text-sm font-semibold">{label}</label>
            <select id={id} name={name} value={value} onChange={onChange} required={required}
                    aria-invalid={Boolean(error)} aria-describedby={error ? `${id}-error` : undefined}
                    className="field">
                <option value="">{required ? '품목을 선택해 주세요' : '전체 품목'}</option>
                {/* 새로고침 후 활성 목록에서 사라진 품목도 오류가 난 행에서 식별할 수 있게 한다. */}
                {required && value && !items.some(item => String(item.id) === value) && (
                    <option value={value} disabled>품목 #{value} (선택할 수 없음)</option>
                )}
                {items.map(item => (
                    <option key={item.id} value={String(item.id)}>{item.name} · {unitLabels[item.baseUnit] ?? item.baseUnit}</option>
                ))}
            </select>
            {error && <p id={`${id}-error`} className="text-sm text-danger">{error}</p>}
        </div>
    )
}

/** 입력 행의 화면 키를 요청 배열의 인덱스와 별도로 유지한다. */
function emptyLine(key) {
    return {key, itemId: '', quantity: ''}
}
