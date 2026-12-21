import { useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { createStocktake, getItemStock, listItemMovements, listItems, listStocktakes } from '../../api/inventoryApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { formatAmount, unitLabels } from '../items/itemDisplay.js'
import { BalancePreview, EntryActions, EntryCard, EntryLayout, useConfirmEntry } from './EntryLayout.jsx'
import { EntryHistory, EntryRow, EntryTime } from './EntryHistory.jsx'
import { canRecordInventory } from './inventoryEntry.js'
import { validateStocktakeQuantity } from './stocktakeForm.js'
import { assertAllPagesAccessible } from '../../utils/pagination.js'

const pageSize = 20
const catalogPageSize = 100
const movementLabels = {
    INITIAL_STOCK: '초기 재고', RECEIPT: '실입고', SALE: '판매',
    CONSUMPTION_ISSUE: '소비 출고', OTHER_ISSUE: '폐기·분실 출고',
    STOCKTAKE_ADJUSTMENT: '실사 조정', CORRECTION: '정정', CANCELLATION: '취소',
}
const dateTime = new Intl.DateTimeFormat('ko-KR', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Seoul',
})

/** 점주와 소속 점원의 실사 입력, 점주의 실사 이력을 제공한다. */
export function StocktakesPage({ account, storeId, onApiError }) {
    const isOwner = account?.role === 'OWNER'
    const canRecord = canRecordInventory(account, storeId)
    const [requestedItem] = useState(() => new URLSearchParams(globalThis.location?.search).get('itemId'))
    const catalogRequest = useMemo(() => createLatestRequest(
        signal => loadAllItems(storeId, signal),
        { initialStatus: 'loading', isEmpty: items => items.length === 0 },
    ), [storeId, requestedItem])
    const catalogState = useSyncExternalStore(catalogRequest.subscribe, catalogRequest.getSnapshot, catalogRequest.getSnapshot)
    const catalog = { ...catalogState, items: catalogState.data ?? [] }
    const [itemId, setItemId] = useState('')
    const [stock, setStock] = useState()
    const [stockError, setStockError] = useState()
    const [stockRetry, setStockRetry] = useState(0)
    const stockReadRequest = useMemo(() => createLatestRequest(
        signal => getItemStock(storeId, itemId, {signal}),
        {initialStatus: 'loading'},
    ), [storeId, itemId, stockRetry])
    const stockReadState = useSyncExternalStore(stockReadRequest.subscribe, stockReadRequest.getSnapshot, stockReadRequest.getSnapshot)
    const confirm = useConfirmEntry(`${storeId}:${itemId}:${canRecord}`)
    const [unavailableItemId, setUnavailableItemId] = useState()
    const [itemIssue, setItemIssue] = useState()
    const [countedQuantity, setCountedQuantity] = useState('')
    const [saving, setSaving] = useState(false)
    const [saveError, setSaveError] = useState()
    const [conflict, setConflict] = useState()
    const [saved, setSaved] = useState()
    const [detail, setDetail] = useState()
    const [historyFilters, setHistoryFilters] = useState({})
    const [historyPage, setHistoryPage] = useState(0)
    const [historyReload, setHistoryReload] = useState(0)
    const historyReadRequest = useMemo(() => createLatestRequest(
        signal => listStocktakes(storeId, {page: historyPage, size: pageSize, ...historyFilters, signal}),
        {initialStatus: isOwner ? 'loading' : 'idle', isEmpty: result => result.items.length === 0},
    ), [isOwner, storeId, historyPage, historyFilters, historyReload])
    const historyReadState = useSyncExternalStore(historyReadRequest.subscribe, historyReadRequest.getSnapshot, historyReadRequest.getSnapshot)
    const history = {pending: historyReadState.pending, error: historyReadState.error, result: historyReadState.data}
    const stockRequest = useRef(0)
    const conflictController = useRef()
    const itemRecoveryController = useRef()
    const itemIdRef = useRef('')
    const catalogSelectionInitialized = useRef(false)

    const selectedItem = catalog.items.find(item => String(item.id) === itemId)
    const itemById = new Map(catalog.items.map(item => [String(item.id), item]))

    useEffect(() => {
        catalogSelectionInitialized.current = false
        void catalogRequest.load()
        return catalogRequest.cancel
    }, [catalogRequest])

    useEffect(() => {
        if (catalogSelectionInitialized.current
            || (catalogState.status !== 'success' && catalogState.status !== 'empty')) return
        catalogSelectionInitialized.current = true
        const items = catalogState.data ?? []
        // 상세에서 이동하는 사이 삭제된 품목 대신 첫 행에 실사를 기록하지 않도록 한다.
        const next = requestedItem == null ? String(items[0]?.id ?? '')
            : items.some(item => String(item.id) === requestedItem) ? requestedItem : ''
        itemIdRef.current = next
        setItemId(next)
    }, [catalogState.data, catalogState.status, requestedItem])

    useEffect(() => {
        if (!itemId || !selectedItem) {
            setStock(undefined)
            setStockError(undefined)
            return undefined
        }
        setStock(undefined)
        setStockError(undefined)
        void stockReadRequest.load().then(() => {
            const state = stockReadRequest.getSnapshot()
            if (itemIdRef.current !== itemId) return
            if (state.status === 'success') setStock(state.data)
            else if (state.status === 'error') {
                setStockError(state.error)
                void onApiError?.(state.error)
            }
        })
        return () => {
            stockReadRequest.cancel()
            conflictController.current?.abort()
            itemRecoveryController.current?.abort()
        }
    }, [itemId, onApiError, selectedItem, stockReadRequest])

    useEffect(() => {
        if (!isOwner) return undefined
        void historyReadRequest.load().then(() => {
            const state = historyReadRequest.getSnapshot()
            if (state.status === 'error') void onApiError?.(state.error)
        })
        return historyReadRequest.cancel
    }, [historyReadRequest, isOwner, onApiError])

    function changeItem(event) {
        const next = event.target.value
        itemIdRef.current = next
        setItemId(next)
        setStock(undefined)
        setItemIssue(undefined)
        setCountedQuantity('')
        setConflict(undefined)
        setSaved(undefined)
        setSaveError(undefined)
    }

    function reset() {
        setCountedQuantity('')
        setConflict(undefined)
        setSaved(undefined)
        setSaveError(undefined)
        if (conflict) setStockRetry(value => value + 1)
    }

    async function submit(event) {
        event.preventDefault()
        // 충돌 후에는 일반 제출이나 Enter로 확인 단계를 건너뛸 수 없다.
        if (conflict || !canRecord || saving || !selectedItem || !stock || unavailableItemId === itemId) return
        await saveStocktake(stock.version, stock.version)
    }

    async function saveStocktake(expectedVersion, startingVersion) {
        if (saving) return
        let submittedQuantity
        try {
            submittedQuantity = validateStocktakeQuantity(countedQuantity)
        } catch (error) {
            setSaveError(error)
            return
        }
        // 충돌 재시도는 변동 목록의 명시적 확인 버튼을 사용한다.
        if (!conflict && !await confirm('실사', [
            ['품목', selectedItem.name],
            ['실물 수량', formatAmount(submittedQuantity, stock.unit)],
            ['현재고', formatAmount(stock.quantity, stock.unit)],
            ['조정 수량', signedInteger(BigInt(submittedQuantity) - BigInt(stock.quantity)) + unitLabels[stock.unit]],
        ])) return
        const previousStock = stock
        setSaving(true)
        setSaveError(undefined)
        setSaved(undefined)
        try {
            const result = await createStocktake(storeId, { itemId, countedQuantity: submittedQuantity, expectedVersion })
            if (itemIdRef.current !== itemId) return
            setStock(result.stock)
            setConflict(undefined)
            setSaveError(undefined)
            setSaved({ id: result.id, stock: result.stock, previousStock, countedQuantity: submittedQuantity })
            setCountedQuantity('')
            if (isOwner) {
                setHistoryPage(0)
                setHistoryReload(value => value + 1)
            }
        } catch (error) {
            if (itemIdRef.current !== itemId) return
            setSaveError(error)
            if (error?.code === 'STOCKTAKE_STALE') await loadConflict(itemId, startingVersion)
            else if (account?.role === 'STAFF' && error?.code === 'RESOURCE_NOT_FOUND') {
                await handleUnavailableItem(itemId, error)
            } else void onApiError?.(error)
        } finally {
            setSaving(false)
        }
    }

    async function handleUnavailableItem(targetItemId, error) {
        itemRecoveryController.current?.abort()
        const controller = new AbortController()
        itemRecoveryController.current = controller
        try {
            const items = await loadAllItems(storeId, controller.signal)
            if (controller.signal.aborted) return
            if (itemIdRef.current !== targetItemId) return
            if (items.some(item => String(item.id) === targetItemId)) {
                catalogRequest.setData(items)
                setSaveError(error)
                return
            }

            const removedItem = catalog.items.find(item => String(item.id) === targetItemId)
            catalogRequest.setData(removedItem ? [...items, removedItem] : items)
            setUnavailableItemId(targetItemId)
            setItemIssue('선택한 품목이 삭제되어 실사를 저장할 수 없습니다. 입력한 수량은 유지했으니 다른 활성 품목을 선택해 주세요.')
            setSaveError(undefined)
        } catch (probeError) {
            if (controller.signal.aborted) return
            if (itemIdRef.current !== targetItemId) return
            if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(probeError?.code)) {
                void onApiError?.(probeError)
            } else {
                setSaveError(error)
            }
        } finally {
            if (itemRecoveryController.current === controller) itemRecoveryController.current = undefined
        }
    }

    async function loadConflict(targetItemId, afterVersion) {
        const requestId = ++stockRequest.current
        conflictController.current?.abort()
        const controller = new AbortController()
        conflictController.current = controller
        setConflict({ loading: true, afterVersion })
        try {
            const result = await listItemMovements(
                storeId,
                targetItemId,
                afterVersion,
                { signal: controller.signal },
            )
            if (itemIdRef.current !== targetItemId || requestId !== stockRequest.current) return
            setStock(result.stock)
            setConflict({ afterVersion, latestStock: result.stock, movements: result.items })
        } catch (error) {
            if (controller.signal.aborted) return
            if (itemIdRef.current !== targetItemId || requestId !== stockRequest.current) return
            setConflict({ afterVersion, error })
            void onApiError?.(error)
        } finally {
            if (conflictController.current === controller) conflictController.current = undefined
        }
    }

    async function retryWithLatestVersion() {
        if (!canRecord || !conflict?.latestStock || saving || unavailableItemId === itemId) return
        await saveStocktake(conflict.latestStock.version, conflict.afterVersion)
    }

    const ownerHistory = <>
        <EntryHistory title="실사" listing={history} page={historyPage} onPage={setHistoryPage} items={catalog.items}
            onSearch={filters => { setHistoryFilters(filters); setHistoryPage(0) }}
            onRetry={() => setHistoryReload(value => value + 1)} empty="조건에 맞는 실사 기록이 없습니다."
            columns={['실물 수량', '구분']}>
            {history.result?.items.map(record => {
                const item = itemById.get(String(record.itemId))
                return <EntryRow key={record.id} item={item} itemId={record.itemId} date={record.countedAt}
                    selected={detail === record} onSelect={() => setDetail(record)}>
                    <td>{formatAmount(record.countedQuantity, item?.baseUnit ?? '')}</td>
                    <td>실사</td>
                </EntryRow>
            })}
        </EntryHistory>
        {detail && <DetailDialog title="실사 상세" onClose={() => setDetail(undefined)} fallbackSelector=".entry-filters summary">
            <div className="entry-detail">
                <strong>{itemById.get(String(detail.itemId))?.name ?? '품목 #' + detail.itemId}</strong>
                <EntryTime value={detail.countedAt} />
                <dl className="entry-facts">
                    <div><dt>실물 수량</dt><dd>{formatAmount(detail.countedQuantity, itemById.get(String(detail.itemId))?.baseUnit ?? '')}</dd></div>
                    <div><dt>실사 전 재고 버전</dt><dd>{formatAmount(detail.expectedVersion, '')}</dd></div>
                </dl>
            </div>
        </DetailDialog>}
    </>

    return <EntryLayout title="실사" history={isOwner && ownerHistory}>
        <EntryCard title="실사" icon="list">
            {catalog.pending && <StatusMessage kind="loading">품목을 불러오는 중입니다.</StatusMessage>}
            <FormError error={catalog.error} />
            {!catalog.pending && !catalog.error && catalog.items.length === 0
                && <StatusMessage kind="empty">실사할 수 있는 활성 품목이 없습니다.</StatusMessage>}
            {canRecord && catalog.items.length > 0 && <form className="entry-form" onSubmit={submit}>
                <label className="grid gap-1.5 font-semibold">품목
                    <select name="itemId" required value={itemId} onChange={changeItem} disabled={saving || catalog.pending}
                        className="field">
                        {!itemId && <option value="">품목을 선택해 주세요</option>}
                        {catalog.items.map(item => <option key={item.id} value={String(item.id)} disabled={unavailableItemId === String(item.id)}>
                            {item.name} · {unitLabels[item.baseUnit] ?? item.baseUnit}{unavailableItemId === String(item.id) ? ' (삭제됨)' : ''}
                        </option>)}
                    </select>
                </label>
                {!itemId && requestedItem != null && <StatusMessage warning>
                    선택한 품목을 찾을 수 없습니다. 실사할 품목을 다시 선택해 주세요.
                </StatusMessage>}
                {itemIssue && unavailableItemId === itemId && <StatusMessage error>{itemIssue}</StatusMessage>}
                {itemId && <BalancePreview label="실사" quantity={countedQuantity} stock={stock} error={stockError}
                    onRefresh={() => setStockRetry(value => value + 1)} disabled={saving} />}
                <FormError error={stockError} />
                <div>
                    <TextField label="실물 수량" name="countedQuantity" suffix={unitLabels[selectedItem?.baseUnit]}
                        placeholder="수량 입력" type="text" inputMode="numeric" pattern="[0-9]+" required value={countedQuantity}
                        disabled={!stock || saving || unavailableItemId === itemId} error={saveError?.fields?.countedQuantity}
                        onChange={event => { setCountedQuantity(event.target.value); setSaveError(undefined); setSaved(undefined) }} />
                    <p className="entry-hint">실물 수량과 현재고의 차이만큼 재고를 조정합니다.
                        {stock && <> · 재고 버전 {formatInteger(stock.version)}</>}</p>
                </div>
                {saveError?.code !== 'STOCKTAKE_STALE' && <FormError error={saveError} />}
                {saved && <StatusMessage kind="success">실사를 저장했습니다. 실물 {formatInteger(saved.countedQuantity)} {unitLabels[saved.stock.unit]},
                    현재고 {formatInteger(saved.stock.quantity)} {unitLabels[saved.stock.unit]}
                    {' '}({signedInteger(BigInt(saved.stock.quantity) - BigInt(saved.previousStock.quantity))} 조정)</StatusMessage>}
                {conflict && <ConflictPanel conflict={conflict} saving={saving} onRetry={retryWithLatestVersion}
                    onReload={() => loadConflict(itemId, conflict.afterVersion)} />}
                <EntryActions title="실사" onReset={reset} pending={saving}
                    disabled={!stock || countedQuantity.trim() === '' || unavailableItemId === itemId || Boolean(conflict)} />
            </form>}
            {!canRecord && <StatusMessage>유효한 이용권이 있는 점주 또는 해당 점포의 점원만 실사를 기록할 수 있습니다.</StatusMessage>}
        </EntryCard>
    </EntryLayout>
}

/** 재고 충돌의 최신 수량과 변동을 보여주고 사용자가 직접 다시 저장하도록 한다. */
function ConflictPanel({ conflict, saving, onRetry, onReload }) {
    return <section className="space-y-3 rounded-lg border border-warning-line bg-warning-soft p-4" aria-labelledby="stocktake-conflict-title">
        <h3 id="stocktake-conflict-title" className="font-semibold">실사 중 재고가 변경되었습니다</h3>
        {conflict.loading && <StatusMessage kind="loading">최신 재고와 변동 내역을 확인하고 있습니다.</StatusMessage>}
        {conflict.error && <><FormError error={conflict.error}/><Button secondary onClick={onReload}>최신 재고 다시 조회</Button></>}
        {conflict.latestStock && <>
            <p>최신 현재고: <strong>{formatInteger(conflict.latestStock.quantity)} {unitLabels[conflict.latestStock.unit] ?? conflict.latestStock.unit}</strong>
                {' '}· 버전 {formatInteger(conflict.latestStock.version)}</p>
            <h4 className="font-semibold">실사 시작 후 재고 변동</h4>
            {conflict.movements.length === 0
                ? <p className="text-sm">조회된 재고 변동이 없습니다.</p>
                : <ul className="divide-y divide-warning-line">{conflict.movements.map(movement => <li key={`${movement.id}-${movement.version}`}
                    className="flex flex-wrap justify-between gap-2 py-2 text-sm">
                    <span>{movementLabels[movement.type] ?? movement.type}</span>
                    <time dateTime={movement.occurredAt}>{dateTime.format(new Date(movement.occurredAt))}</time>
                    <span>{signedInteger(movement.quantityDelta)} {unitLabels[conflict.latestStock.unit] ?? conflict.latestStock.unit}</span>
                </li>)}</ul>}
            <p className="text-sm">입력한 실물 수량은 유지했습니다. 차이를 확인한 다음에만 최신 버전으로 다시 저장됩니다.</p>
            <Button type="button" disabled={saving} onClick={onRetry}>최신 재고 확인 후 다시 저장</Button>
        </>}
    </section>
}

/** 활성 품목 전체를 페이지 단위로 조회한다. */
async function loadAllItems(storeId, signal) {
    const first = await listItems(storeId, {
        page: 0, size: catalogPageSize, signal,
    })
    assertAllPagesAccessible(first.totalElements, catalogPageSize)
    const items = [...first.items]
    const pageCount = Math.ceil(Number(first.totalElements) / catalogPageSize)

    for (let page = 1; page < pageCount; page += 1) {
        const result = await listItems(storeId, {
            page, size: catalogPageSize, signal,
        })
        items.push(...result.items)
    }
    return items
}

/** 큰 정수 응답을 반올림하지 않고 화면에 표시한다. */
function formatInteger(value) {
    return new Intl.NumberFormat('ko-KR').format(BigInt(value ?? 0))
}

/** 재고 변동량의 부호를 유지해 화면에 표시한다. */
function signedInteger(value) {
    const number = BigInt(value ?? 0)
    return `${number > 0n ? '+' : ''}${new Intl.NumberFormat('ko-KR').format(number)}`
}
