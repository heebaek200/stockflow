import { useCallback, useEffect, useRef, useState } from 'react'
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
export function ItemStockPanel({ storeId, itemId, canInitialize, onStockChanged, onReadError }) {
    const [stock, setStock] = useState()
    const [stockError, setStockError] = useState()
    const [refresh, setRefresh] = useState(0)
    const [quantity, setQuantity] = useState('')
    const [saved, setSaved] = useState(false)
    const [alreadyRecorded, setAlreadyRecorded] = useState(false)
    const [history, setHistory] = useState()
    const save = useRequestState()
    const historyRequest = useRequestState()

    const latestStock = useRef()
    const historyController = useRef()

    /** 같은 품목의 오래된 현재고는 건너뛰고, 채택한 결과는 상세와 목록에 함께 반영한다. */
    const applyStock = useCallback(next => {
        const current = latestStock.current
        if (current && BigInt(next.version) < BigInt(current.version)) return

        latestStock.current = next
        setStock(next)
        setStockError(undefined)
        onStockChanged?.(next)
    }, [onStockChanged])

    useEffect(() => {
        let active = true
        const controller = new AbortController()
        const stockAtStart = latestStock.current
        setStockError(undefined)

        getItemStock(storeId, itemId, { signal: controller.signal }).then(result => {
            if (active) applyStock(result)
        }).catch(error => {
            if (!active) return

            // 현재고가 이미 갱신됐어도 접근 거절 응답은 부모 화면에 전달한다.
            void onReadError?.(error)
            if (latestStock.current === stockAtStart) setStockError(error)
        })

        return () => {
            active = false
            controller.abort()
        }
    }, [storeId, itemId, refresh, applyStock, onReadError])

    useEffect(() => () => historyController.current?.abort(), [storeId, itemId])

    const initialized = alreadyRecorded || (stock != null && String(stock.version) !== '0')
    const pending = save.pending || historyRequest.pending
    const visibleMovements = [...(history?.items ?? [])].sort((left, right) => {
        const byOccurredAt = Date.parse(right.occurredAt) - Date.parse(left.occurredAt)
        if (byOccurredAt !== 0) return byOccurredAt

        const leftId = BigInt(left.id)
        const rightId = BigInt(right.id)
        return leftId > rightId ? -1 : leftId < rightId ? 1 : 0
    })

    function submit(event) {
        event.preventDefault()
        if (pending || initialized) return

        return save.run(async () => {
            try {
                const result = await createInitialStock(storeId, itemId, validateInitialStock(quantity))
                applyStock(result.stock)
                setSaved(true)

                // 저장 전 이력이 계속 표시되지 않도록 비운다. 다음 조회는 버전 0부터 시작한다.
                setHistory(undefined)
                historyRequest.clearError()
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
            historyController.current?.abort()
            const controller = new AbortController()
            historyController.current = controller
            try {
                // 마지막으로 받은 이력 버전 이후의 변동만 이어서 조회한다.
                const result = await listItemMovements(storeId, itemId, history?.version ?? 0, { signal: controller.signal })
                setHistory({
                    version: result.stock.version,
                    items: [...(history?.items ?? []), ...result.items],
                })
                applyStock(result.stock)
            } catch (error) {
                if (controller.signal.aborted) return
                // 점포 접근 여부는 부모 화면에서 확인한다. 이력 오류도 화면에 남긴다.
                void onReadError?.(error)
                throw error
            } finally {
                if (historyController.current === controller) historyController.current = undefined
            }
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
            {history && visibleMovements.length === 0 && <StatusMessage>재고 변동 이력이 없습니다.</StatusMessage>}
            {history && visibleMovements.length > 0 && (
                <div className="overflow-x-auto">
                    <table aria-label="재고 변동 이력" className="w-full min-w-[27rem] table-fixed text-sm">
                        <colgroup>
                            <col className="w-[30%]" />
                            <col className="w-[50%]" />
                            <col className="w-[20%]" />
                        </colgroup>
                        <thead className="sr-only">
                            <tr><th scope="col">변동 사항</th><th scope="col">시간</th><th scope="col">수량</th></tr>
                        </thead>
                        <tbody className="divide-y divide-[#dce4dc]">
                            {visibleMovements.map(movement => (
                                <tr key={movement.id}>
                                    <td className="py-2 pr-2 whitespace-nowrap">{movementLabels[movement.type] ?? movement.type}</td>
                                    <td className="px-2 py-2 text-center tabular-nums whitespace-nowrap">
                                        <time dateTime={movement.occurredAt}>{recordedTime.format(new Date(movement.occurredAt))}</time>
                                    </td>
                                    <td className="py-2 pl-2 text-right tabular-nums whitespace-nowrap">
                                        {String(movement.quantityDelta)} {stock?.unit}
                                    </td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            )}
        </section>
    )
}
