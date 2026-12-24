import { useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { createInitialStock, getItemStock, listItemMovements } from '../../api/inventoryApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { validateInitialStock } from './itemForm.js'
import { AccessErrorNotice, EntitlementNotice } from '../AccessErrorPage.jsx'

import { StockBadge } from './ItemList.jsx'
import { formatAmount, kindLabels, stockState, unitLabels } from './itemDisplay.js'
import { MovementHistory } from './MovementHistory.jsx'

/** 수량이 0이거나 기준이 없을 때에도 두 상태를 분명히 구분한다. */
function Overview({ item, stock, owner }) {
    const limit = value => value == null ? '미설정' : formatAmount(value, item.baseUnit)
    return <div className="item-overview">
        <div className="flex flex-wrap items-center gap-2 font-semibold">
            <span className="text-sm text-muted">현재고</span>
            <strong className="mr-auto text-2xl font-extrabold tracking-tight">{formatAmount(stock?.quantity, stock?.unit)}</strong>
            <StockBadge state={stockState(item, stock)} />
        </div>
        <dl>
            <div><dt>유형</dt><dd>{kindLabels[item.itemKind]}</dd></div>
            <div><dt>기본 판매 단가</dt><dd>{formatAmount(item.defaultSaleUnitPrice, '원')}</dd></div>
            {owner && <>
                <div><dt>부족 기준</dt><dd>{limit(item.shortageThreshold)}</dd></div>
                <div><dt>과잉 기준</dt><dd>{limit(item.overstockThreshold)}</dd></div>
            </>}
        </dl>
    </div>
}

/** 선택 품목의 현재고와 변동을 조회하고, 초기 재고를 한 번 저장한다. */
export function ItemStockPanel({ storeId, item, account, owner, canInitialize, canRecord, onStockChanged, onReadError,
    onSaving, busy, onEdit, onDelete }) {
    const itemId = String(item.id)
    const [stock, setStock] = useState()
    const [stockError, setStockError] = useState()
    const [refresh, setRefresh] = useState(0)
    const [quantity, setQuantity] = useState('')
    const [saved, setSaved] = useState(false)
    const [alreadyRecorded, setAlreadyRecorded] = useState(false)
    const [history, setHistory] = useState()
    const save = useRequestState()
    const writeDenied = ['ENTITLEMENT_REQUIRED', 'ACCESS_DENIED'].includes(save.error?.code)
    const [cursor, setCursor] = useState({ version: 0 })
    const movementRequest = useMemo(() => createLatestRequest(
        signal => listItemMovements(storeId, itemId, cursor.version, {signal}),
        {initialStatus: 'loading', isEmpty: result => result.items.length === 0},
    ), [storeId, itemId, cursor])
    const movementState = useSyncExternalStore(movementRequest.subscribe, movementRequest.getSnapshot, movementRequest.getSnapshot)
    const loading = movementState.pending
    const [historyError, setHistoryError] = useState()
    const [initialForm, setInitialForm] = useState(false)
    const latestStock = useRef()
    const saving = useRef(false)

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

    useEffect(() => {
        setHistoryError(undefined)
        // 탭 이동은 이미 받은 내역을 사용한다. 새로고침만 마지막 변동 버전부터 이어서 조회한다.
        void movementRequest.load().then(() => {
            const state = movementRequest.getSnapshot()
            if (state.status === 'success' || state.status === 'empty') {
                const result = state.data
                setHistory(previous => ({
                    version: result.stock.version,
                    items: [...(previous?.items ?? []), ...result.items],
                }))
                applyStock(result.stock)
            } else if (state.status === 'error') {
                setHistoryError(state.error)
                void onReadError?.(state.error)
            }
        })
        return movementRequest.cancel
    }, [movementRequest, applyStock, onReadError])

    const initialized = alreadyRecorded || (stock != null && String(stock.version) !== '0')
    const canSetInitial = canInitialize && stock && !stockError && !initialized

    /** 기록 후 전체 이력을 다시 읽어 수량 0인 초기 변동까지 보여 준다. */
    function restartHistory() {
        setHistory(undefined)
        setCursor({ version: 0 })
    }

    function submit(event) {
        event.preventDefault()
        if (busy || saving.current || loading || !canSetInitial || writeDenied) return
        saving.current = true
        onSaving(true)
        return save.run(async () => {
            try {
                const result = await createInitialStock(storeId, itemId, validateInitialStock(quantity))
                applyStock(result.stock)
                setSaved(true)
                setInitialForm(false)
                restartHistory()
            } catch (error) {
                if (error?.code === 'INITIAL_STOCK_ALREADY_STARTED') {
                    setAlreadyRecorded(true)
                    setRefresh(current => current + 1)
                    restartHistory()
                }
                throw error
            } finally {
                saving.current = false
                onSaving(false)
            }
        })
    }

    return <>
        <Overview item={item} stock={stock} owner={owner} />
        {stockError && <div className="mt-2 space-y-2">
            <FormError error={stockError} />
            <Button secondary onClick={() => setRefresh(current => current + 1)}>현재고 다시 조회</Button>
        </div>}
        {!stock && !stockError && <StatusMessage kind="loading">현재고를 불러오는 중입니다.</StatusMessage>}
        {saved && <StatusMessage kind="success">초기 재고를 기록했습니다.</StatusMessage>}
        {canSetInitial && initialForm && <form className="mt-4 grid gap-3" onSubmit={submit}>
            <TextField label={`초기 재고 수량 (${unitLabels[stock.unit] ?? stock.unit})`} name="quantity"
                type="text" inputMode="numeric" pattern="[0-9]+" required disabled={busy || writeDenied}
                value={quantity} error={save.error?.fields?.quantity} autoFocus
                onChange={event => { setQuantity(event.target.value); save.clearError() }} />
            <p className="text-sm text-muted">0도 저장할 수 있습니다. 첫 기록 이후에는 실사로 수량을 조정합니다.</p>
            <div className="flex flex-wrap justify-end gap-2">
                <Button secondary disabled={busy} onClick={() => { setInitialForm(false); save.clearError() }}>취소</Button>
                <Button type="submit" disabled={busy || loading || writeDenied}>{save.pending ? '저장 중…' : '초기 재고 저장'}</Button>
            </div>
        </form>}
        {!['ENTITLEMENT_REQUIRED', 'ACCESS_DENIED'].includes(save.error?.code) && (
            <FormError error={save.error} />
        )}
        {save.error?.code === 'ENTITLEMENT_REQUIRED' && (
            <EntitlementNotice account={account} error={save.error} />
        )}
        {save.error?.code === 'ACCESS_DENIED' && (
            <AccessErrorNotice account={account} error={save.error} />
        )}

        <MovementHistory history={history} pending={loading} error={historyError} unit={stock?.unit ?? item.baseUnit}
            disabled={busy} onRefresh={() => setCursor({ version: history?.version ?? 0 })} />
        {!(canSetInitial && initialForm) && (onEdit || onDelete || canRecord) && <div className="item-actions">
            {onDelete && <button className="header-icon mr-auto text-danger" type="button"
                aria-label="품목 삭제" title="품목 삭제" disabled={busy} onClick={onDelete}><Icon name="trash" /></button>}
            {onEdit && <Button secondary disabled={busy} onClick={onEdit}><Icon name="edit" size={16} />품목 수정</Button>}
            {canSetInitial ? <Button disabled={busy || loading} onClick={() => setInitialForm(true)}>
                <Icon name="plus" size={16} />초기 재고 입력
            </Button> : canRecord && (!owner || initialized) && !busy && <a className="action action-primary"
                href={`/stores/${encodeURIComponent(storeId)}/stocktakes?itemId=${encodeURIComponent(itemId)}`}>
                <Icon name="list" size={16} />실사 입력
            </a>}
        </div>}
    </>
}
