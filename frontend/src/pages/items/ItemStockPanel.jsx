import { useEffect, useState } from 'react'
import { createInitialStock, getItemStock, listItemMovements } from '../../api/inventoryApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { validateInitialStock } from './itemForm.js'

const movementLabels = {
    INITIAL_STOCK: '초기 재고',
    RECEIPT: '실입고',
    SALE: '판매',
    CONSUMPTION_ISSUE: '소비 출고',
    OTHER_ISSUE: '폐기·분실 출고',
    STOCKTAKE_ADJUSTMENT: '실사 조정',
    CORRECTION: '정정',
    CANCELLATION: '취소',
}

const recordedTime = new Intl.DateTimeFormat('ko-KR', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Seoul',
})

/** 선택 품목의 현재고와 변동을 조회하고, 초기 재고를 한 번 저장한다. */
export function ItemStockPanel({ storeId, itemId, canInitialize, onStockChanged }) {
    const [stock, setStock] = useState()
    const [stockError, setStockError] = useState()
    const [refresh, setRefresh] = useState(0)
    const [quantity, setQuantity] = useState('')
    const [saved, setSaved] = useState(false)
    const [alreadyRecorded, setAlreadyRecorded] = useState(false)
    const [history, setHistory] = useState()
    const save = useRequestState()
    const historyRequest = useRequestState()

    useEffect(() => {
        let active = true
        setStockError(undefined)

        getItemStock(storeId, itemId).then(result => {
            if (active) setStock(result)
        }).catch(error => {
            if (active) setStockError(error)
        })

        return () => { active = false }
    }, [storeId, itemId, refresh])

    const initialized = alreadyRecorded || (stock != null && String(stock.version) !== '0')
    const pending = save.pending || historyRequest.pending

    function submit(event) {
        event.preventDefault()
        if (pending || initialized) return

        return save.run(async () => {
            try {
                const result = await createInitialStock(storeId, itemId, validateInitialStock(quantity))
                setStock(result.stock)
                setSaved(true)
                onStockChanged?.(result.stock)
            } catch (error) {
                if (error?.code === 'INITIAL_STOCK_ALREADY_STARTED') {
                    // 다른 요청이 먼저 재고를 기록했다면 재입력을 닫고 최신 현재고를 확인한다.
                    setAlreadyRecorded(true)
                    setRefresh(current => current + 1)
                }
                throw error
            }
        })
    }

    function loadHistory() {
        if (pending) return

        return historyRequest.run(async () => {
            // 변동이 없더라도 응답의 현재고 버전을 다음 조회의 시작점으로 사용한다.
            const result = await listItemMovements(storeId, itemId, history?.version ?? 0)
            setHistory({
                version: result.stock.version,
                items: [...(history?.items ?? []), ...result.items],
            })
            setStock(result.stock)
            setStockError(undefined)
            onStockChanged?.(result.stock)
        })
    }

    return (
        <section className="space-y-4">
            <h3 className="font-semibold">현재고와 변동 내역</h3>
            {stockError && <>
                <FormError error={stockError} />
                <Button secondary onClick={() => setRefresh(current => current + 1)}>현재고 다시 조회</Button>
            </>}
            {!stock && !stockError && <StatusMessage>현재고를 불러오는 중입니다.</StatusMessage>}
            {stock && <p>현재고 <strong>{String(stock.quantity)} {stock.unit}</strong></p>}

            {saved && <StatusMessage>초기 재고를 기록했습니다.</StatusMessage>}
            {canInitialize && initialized && (
                <p className="text-sm text-[#496452]">이미 재고 기록이 있습니다. 수량은 실사에서 확인해 주세요.</p>
            )}
            {canInitialize && stock && !stockError && !initialized && (
                <form className="space-y-3" onSubmit={submit}>
                    <TextField label={`초기 재고 수량 (${stock.unit})`} name="quantity"
                               type="text" inputMode="numeric" pattern="[0-9]+" required
                               disabled={pending} value={quantity} error={save.error?.fields?.quantity}
                               onChange={event => { setQuantity(event.target.value); save.clearError() }} />
                    <Button type="submit" disabled={pending}>{save.pending ? '저장 중…' : '초기 재고 저장'}</Button>
                </form>
            )}
            <FormError error={save.error} />

            <Button secondary disabled={pending} onClick={loadHistory}>
                {historyRequest.pending ? '조회 중…' : history ? '새 변동 확인' : '변동 이력 보기'}
            </Button>
            <FormError error={historyRequest.error} />
            {history && history.items.length === 0 && <StatusMessage>재고 변동 이력이 없습니다.</StatusMessage>}
            {history && history.items.length > 0 && (
                <ul className="divide-y divide-[#dce4dc]">
                    {history.items.map(movement => (
                        <li key={movement.id} className="flex flex-wrap items-center justify-between gap-2 py-2 text-sm">
                            <span>{movementLabels[movement.type] ?? movement.type}</span>
                            <time dateTime={movement.occurredAt}>{recordedTime.format(new Date(movement.occurredAt))}</time>
                            <span>{String(movement.quantityDelta)} {stock?.unit}</span>
                        </li>
                    ))}
                </ul>
            )}
        </section>
    )
}