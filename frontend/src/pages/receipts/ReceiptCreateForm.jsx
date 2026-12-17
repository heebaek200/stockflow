import {useEffect, useId, useRef, useState} from 'react'
import {getItemStock} from '../../api/inventoryApi.js'
import {FormError} from '../../components/forms/FormError.jsx'
import {TextField} from '../../components/forms/TextField.jsx'
import {Button} from '../../components/ui/Button.jsx'
import {StatusMessage} from '../../components/ui/StatusMessage.jsx'
import {useRequestState} from '../../hooks/useRequestState.js'
import {validateReceiptForm} from './receiptForm.js'

/** 다품목 입고를 한 요청으로 제출하고, 저장 실패 시 입력과 행별 오류를 유지한다. */
export function ReceiptCreateForm({
    storeId, items, onSave, onReadError, retryError, onClearRetryError, outcomeUnknown = false, initialBody,
    stockRefreshToken = 0,
}) {
    const [receivedAt, setReceivedAt] = useState(() => initialBody?.receivedAt.slice(0, 16) ?? '')
    const [lines, setLines] = useState(() => initialBody?.items.map((line, key) => ({...line, key})) ?? [emptyLine(0)])
    const nextKey = useRef(lines.length)
    const save = useRequestState()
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

    function submit(event) {
        event.preventDefault()
        if (save.pending || outcomeUnknown) return

        onClearRetryError?.()
        return save.run(async () => {
            await onSave(validateReceiptForm({receivedAt, items: lines}))

            // 서버가 저장을 확정한 뒤에만 폼을 비운다.
            setReceivedAt('')
            setLines([emptyLine(nextKey.current++)])
        })
    }

    return (
        <form className="panel space-y-4" onSubmit={submit}>
            <h2 className="text-xl font-bold">실입고 등록</h2>
            {items.length === 0 && <StatusMessage>입고할 활성 품목이 없습니다.</StatusMessage>}
            <fieldset disabled={save.pending || outcomeUnknown || items.length === 0} className="space-y-4">
                <TextField label="실입고 시각 (한국 시간)" name="receivedAt"
                           type="datetime-local" step={60} required value={receivedAt} error={fields?.receivedAt}
                           onChange={event => {
                               setReceivedAt(event.target.value);
                               clearErrors()
                           }}/>

                {lines.map(({key, itemId, quantity}, index) => {
                    const field = `items[${index}]`
                    const selected = items.find(item => String(item.id) === itemId)

                    return (
                        <fieldset key={key} className="space-y-3 rounded-lg border border-[#dce4dc] p-4">
                            <legend className="px-1 font-semibold">입고 품목 {index + 1}</legend>
                            <ReceiptItemSelect label={`품목 ${index + 1}`} name={`${field}.itemId`}
                                               items={items} required value={itemId} error={fields?.[`${field}.itemId`]}
                                               onChange={event => changeLine(key, 'itemId', event.target.value)}/>

                            <TextField label={`수량 ${index + 1}${selected ? ` (${selected.baseUnit})` : ''}`}
                                       name={`${field}.quantity`} type="text" inputMode="numeric" pattern="[0-9]+"
                                       required
                                       value={quantity} error={fields?.[`${field}.quantity`]}
                                       onChange={event => changeLine(key, 'quantity', event.target.value)}/>

                            {itemId && <ReceiptStockHint key={itemId} storeId={storeId}
                                                         itemId={itemId} onReadError={onReadError}
                                                         refreshToken={stockRefreshToken}/>}

                            {lines.length > 1 && (
                                <Button secondary onClick={() => removeLine(key)}>품목 {index + 1} 제거</Button>
                            )}
                        </fieldset>
                    )
                })}

                <div className="flex flex-wrap gap-3">
                    <Button type="submit">{save.pending ? '저장 중…' : '입고 저장'}</Button>
                    <Button secondary onClick={addLine}>품목 추가</Button>
                </div>
            </fieldset>

            <FormError error={error}/>
            {fields?.items && <StatusMessage error>{fields.items}</StatusMessage>}
        </form>
    )
}

/** 등록 폼과 이력 필터에서 품목 이름과 기준 단위를 같은 방식으로 표시한다. */
export function ReceiptItemSelect({label, name, items, value, onChange, error, required = false}) {
    const id = useId()

    return (
        <div className="space-y-1">
            <label htmlFor={id} className="block text-sm font-semibold">{label}</label>
            <select id={id} name={name} value={value} onChange={onChange} required={required}
                    aria-invalid={Boolean(error)} aria-describedby={error ? `${id}-error` : undefined}
                    className="w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5">
                <option value="">{required ? '품목을 선택해 주세요' : '전체 품목'}</option>
                {/* 새로고침 후 활성 목록에서 사라진 품목도 오류가 난 행에서 식별할 수 있게 한다. */}
                {required && value && !items.some(item => String(item.id) === value) && (
                    <option value={value} disabled>품목 #{value} (선택할 수 없음)</option>
                )}
                {items.map(item => (
                    <option key={item.id} value={String(item.id)}>{item.name} · {item.baseUnit}</option>
                ))}
            </select>
            {error && <p id={`${id}-error`} className="text-sm text-[#912f28]">{error}</p>}
        </div>
    )
}

/** 선택한 품목의 현재고를 조회하고, 다른 품목으로 바뀌었을 때 이전 응답을 버린다. */
function ReceiptStockHint({storeId, itemId, onReadError, refreshToken}) {
    const [state, setState] = useState({})

    useEffect(() => {
        let active = true
        const controller = new AbortController()

        getItemStock(storeId, itemId, { signal: controller.signal }).then(stock => {
            if (active) setState({stock})
        }).catch(error => {
            if (!active) return
            setState({error})
            void onReadError?.(error)
        })

        return () => {
            active = false
            controller.abort()
        }
    }, [storeId, itemId, onReadError, refreshToken])

    if (state.error) return <FormError error={state.error}/>
    if (!state.stock) return <StatusMessage>현재고를 불러오는 중입니다.</StatusMessage>

    return <p>현재고 <strong>{String(state.stock.quantity)} {state.stock.unit}</strong></p>
}

/** 입력 행의 화면 키를 요청 배열의 인덱스와 별도로 유지한다. */
function emptyLine(key) {
    return {key, itemId: '', quantity: ''}
}
