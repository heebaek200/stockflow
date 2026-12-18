import { useEffect, useRef, useState } from 'react'
import { createStocktake, getItemStock, listItemMovements, listItems, listStocktakes } from '../../api/inventoryApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { validateReceiptFilters } from '../receipts/receiptForm.js'
import { validateStocktakeQuantity } from './stocktakeForm.js'
import { assertAllPagesAccessible, isMaxPage } from '../../utils/pagination.js'

const pageSize = 20
const catalogPageSize = 100
const unitLabels = { EA: '개', G: 'g', ML: 'mL' }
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
    const canRecord = isOwner
        ? account.ownerContext?.entitlementState === 'ACTIVE'
        : account?.role === 'STAFF' && account.entitlementActive === true
            && String(account.staffContext?.storeId ?? '') === String(storeId)
    const [catalog, setCatalog] = useState({ pending: true, items: [] })
    const [itemId, setItemId] = useState('')
    const [stock, setStock] = useState()
    const [stockError, setStockError] = useState()
    const [unavailableItemId, setUnavailableItemId] = useState()
    const [itemIssue, setItemIssue] = useState()
    const [countedQuantity, setCountedQuantity] = useState('')
    const [saving, setSaving] = useState(false)
    const [saveError, setSaveError] = useState()
    const [conflict, setConflict] = useState()
    const [saved, setSaved] = useState()
    const [historyDraft, setHistoryDraft] = useState({ fromDate: '', toDate: '', itemId: '' })
    const [historyFilters, setHistoryFilters] = useState({})
    const [historyFilterError, setHistoryFilterError] = useState()
    const [historyPage, setHistoryPage] = useState(0)
    const [history, setHistory] = useState({})
    const [historyReload, setHistoryReload] = useState(0)
    const stockRequest = useRef(0)
    const conflictController = useRef()
    const itemRecoveryController = useRef()
    const historyRequest = useRef(0)
    const itemIdRef = useRef('')

    const selectedItem = catalog.items.find(item => String(item.id) === itemId)
    const itemById = new Map(catalog.items.map(item => [String(item.id), item]))

    useEffect(() => {
        let active = true
        const controller = new AbortController()
        setCatalog({ pending: true, items: [] })
        loadAllItems(storeId, controller.signal).then(items => {
            if (!active) return
            setCatalog({ pending: false, items })
            setItemId(current => {
                const next = items.some(item => String(item.id) === current) ? current : String(items[0]?.id ?? '')
                itemIdRef.current = next
                return next
            })
        }).catch(error => {
            if (active) setCatalog({ pending: false, error, items: [] })
        })
        return () => {
            active = false
            controller.abort()
        }
    }, [storeId])

    useEffect(() => {
        if (!itemId || !selectedItem) {
            setStock(undefined)
            setStockError(undefined)
            return undefined
        }
        const requestId = ++stockRequest.current
        let active = true
        const controller = new AbortController()
        setStock(undefined)
        setStockError(undefined)
        getItemStock(storeId, itemId, { signal: controller.signal }).then(result => {
            if (active && requestId === stockRequest.current && itemIdRef.current === itemId) setStock(result)
        }).catch(error => {
            if (active && requestId === stockRequest.current && itemIdRef.current === itemId) {
                setStockError(error)
                void onApiError?.(error)
            }
        })
        return () => {
            active = false
            stockRequest.current += 1
            controller.abort()
            conflictController.current?.abort()
            itemRecoveryController.current?.abort()
        }
    }, [itemId, onApiError, selectedItem, storeId])

    useEffect(() => {
        if (!isOwner) {
            setHistory({})
            return undefined
        }
        const requestId = ++historyRequest.current
        let active = true
        const controller = new AbortController()
        setHistory({ pending: true })
        listStocktakes(storeId, { page: historyPage, size: pageSize, ...historyFilters, signal: controller.signal, }).then(result => {
            if (active && requestId === historyRequest.current) setHistory({ result })
        }).catch(error => {
            if (active && requestId === historyRequest.current) {
                setHistory({ error })
                void onApiError?.(error)
            }
        })
        return () => {
            active = false
            controller.abort()
        }
    }, [historyFilters, historyPage, historyReload, isOwner, onApiError, storeId])

    function changeItem(event) {
        const next = event.target.value
        itemIdRef.current = next
        setItemId(next)
        setItemIssue(undefined)
        setCountedQuantity('')
        setConflict(undefined)
        setSaved(undefined)
        setSaveError(undefined)
    }

    function changeHistoryFilter(event) {
        setHistoryDraft(current => ({ ...current, [event.target.name]: event.target.value }))
        setHistoryFilterError(undefined)
    }

    function searchHistory(event) {
        event.preventDefault()
        try {
            const filters = validateReceiptFilters(historyDraft)
            setHistoryFilterError(undefined)
            setHistoryFilters(filters)
            setHistoryPage(0)
        } catch (error) {
            setHistoryFilterError(error)
        }
    }

    async function submit(event) {
        event?.preventDefault()
        if (!canRecord || saving || !itemId || !stock || unavailableItemId === itemId) return
        const expectedVersion = conflict?.latestStock?.version ?? stock.version
        await saveStocktake(expectedVersion, conflict?.afterVersion ?? stock.version)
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
                setCatalog({ pending: false, items })
                setSaveError(error)
                return
            }

            const removedItem = catalog.items.find(item => String(item.id) === targetItemId)
            setCatalog({
                pending: false,
                items: removedItem
                    ? [...items, removedItem]
                    : items,
            })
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
        if (!conflict?.latestStock || saving) return
        await saveStocktake(conflict.latestStock.version, conflict.afterVersion)
    }

    const historyResult = history.result
    const hasNext = historyResult && !isMaxPage(historyPage)
        && (BigInt(historyPage) + 1n) * BigInt(historyResult.size) < BigInt(historyResult.totalElements)

    return (
        <section className="space-y-6">
            <header>
                <p className="mb-2 text-sm font-semibold tracking-wide text-[#53745d]">INVENTORY</p>
                <h1 className="page-title">실사</h1>
                <p className="mt-2 text-sm text-[#5d6f62]">실물 수량을 입력하고 현재고와 차이를 확인합니다.</p>
            </header>

            <section className="panel space-y-4" aria-labelledby="stocktake-title">
                <h2 id="stocktake-title" className="text-xl font-bold">실물 확인</h2>
                {catalog.pending && <StatusMessage>품목을 불러오는 중입니다.</StatusMessage>}
                {catalog.error && <FormError error={catalog.error} />}
                {!catalog.pending && !catalog.error && catalog.items.length === 0
                    && <StatusMessage>실사할 수 있는 활성 품목이 없습니다.</StatusMessage>}
                {canRecord && catalog.items.length > 0 && <form className="grid gap-4 sm:max-w-xl" onSubmit={submit}>
                    <label className="grid gap-1 text-sm font-semibold">
                        품목
                        <select name="itemId" required value={itemId} onChange={changeItem} disabled={saving || catalog.pending}
                            className="w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5 outline-offset-2 focus-visible:outline-2 focus-visible:outline-[#326047]">
                            {catalog.items.map(item => <option key={item.id} value={String(item.id)} disabled={unavailableItemId === String(item.id)}>
                                {item.name} · {unitLabels[item.baseUnit] ?? item.baseUnit}{unavailableItemId === String(item.id) ? ' (삭제됨)' : ''}
                            </option>)}
                        </select>
                    </label>
                    {itemIssue && unavailableItemId === itemId && <StatusMessage error>{itemIssue}</StatusMessage>}
                    <div className="rounded-lg bg-[#f5f7f3] p-3 text-sm" aria-live="polite">
                        현재고 <strong>{stock ? `${formatInteger(stock.quantity)} ${unitLabels[stock.unit] ?? stock.unit}` : stockError ? '조회 실패' : '조회 중'}</strong>
                        {stock && <span className="ml-2 text-[#5d6f62]">재고 버전 {formatInteger(stock.version)}</span>}
                        {stockError && <FormError error={stockError} />}
                    </div>
                    <TextField label={`확인한 수량 (${unitLabels[stock?.unit] ?? stock?.unit ?? ''})`} name="countedQuantity"
                        type="text" inputMode="numeric" pattern="[0-9]+" required value={countedQuantity}
                        disabled={!stock || saving || unavailableItemId === itemId} error={saveError?.fields?.countedQuantity}
                        onChange={event => { setCountedQuantity(event.target.value); setSaveError(undefined); setSaved(undefined) }} />
                    <FormError error={saveError} />
                    <Button type="submit" disabled={!canRecord || !stock || saving || countedQuantity.trim() === ''
                        || unavailableItemId === itemId || Boolean(conflict)}>
                        {saving ? '저장 중…' : '실사 저장'}
                    </Button>
                </form>}
                {!canRecord && <StatusMessage>유효한 이용권이 있는 점주 또는 해당 점포의 점원만 실사를 기록할 수 있습니다.</StatusMessage>}
                {saved && <StatusMessage>실사를 저장했습니다. 실물 {formatInteger(saved.countedQuantity)} {unitLabels[saved.stock.unit] ?? saved.stock.unit},
                    현재고 {formatInteger(saved.stock.quantity)} {unitLabels[saved.stock.unit] ?? saved.stock.unit}
                    {' '}({signedInteger(BigInt(saved.stock.quantity) - BigInt(saved.previousStock.quantity))} 조정)</StatusMessage>}
                {conflict && <ConflictPanel conflict={conflict} saving={saving} onRetry={retryWithLatestVersion}
                    onReload={() => loadConflict(itemId, conflict.afterVersion)} />}
            </section>

            {isOwner && <section className="panel space-y-4" aria-labelledby="stocktake-history-title">
                <h2 id="stocktake-history-title" className="text-xl font-bold">실사 이력</h2>
                <form className="space-y-3" onSubmit={searchHistory}>
                    <div className="grid gap-3 sm:grid-cols-3">
                        <TextField label="기간 시작" name="fromDate" type="date" value={historyDraft.fromDate}
                            error={historyFilterError?.fields?.fromDate} onChange={changeHistoryFilter} />
                        <TextField label="기간 끝" name="toDate" type="date" value={historyDraft.toDate}
                            error={historyFilterError?.fields?.toDate} onChange={changeHistoryFilter} />
                        <label className="grid gap-1 text-sm font-semibold">
                            품목
                            <select name="itemId" value={historyDraft.itemId} onChange={changeHistoryFilter}
                                className="w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5">
                                <option value="">전체 품목</option>
                                {catalog.items.map(item => <option key={item.id} value={String(item.id)}>{item.name}</option>)}
                            </select>
                        </label>
                    </div>
                    <Button type="submit">조회</Button>
                    <FormError error={historyFilterError} />
                </form>
                {history.pending && <StatusMessage>실사 이력을 불러오는 중입니다.</StatusMessage>}
                {history.error && <div className="space-y-2"><FormError error={history.error}/>
                    <Button secondary onClick={() => setHistoryReload(value => value + 1)}>이력 다시 조회</Button></div>}
                {!history.pending && historyResult?.items.length === 0
                    && <StatusMessage>조건에 맞는 실사 기록이 없습니다.</StatusMessage>}
                {historyResult?.items.length > 0 && <div className="overflow-x-auto">
                    <table className="w-full text-left text-sm">
                        <thead><tr>
                            <th scope="col" className="px-3 py-2">실사 시각</th>
                            <th scope="col" className="px-3 py-2">품목</th>
                            <th scope="col" className="px-3 py-2">실물 수량</th>
                        </tr></thead>
                        <tbody>{historyResult.items.map(record => <tr key={record.id} className="border-t border-[#dce4dc]">
                            <td className="px-3 py-2"><time dateTime={record.countedAt}>{dateTime.format(new Date(record.countedAt))}</time></td>
                            <td className="px-3 py-2">{itemById.get(String(record.itemId))?.name ?? `품목 #${record.itemId}`}</td>
                            <td className="px-3 py-2">{formatInteger(record.countedQuantity)} {unitLabels[itemById.get(String(record.itemId))?.baseUnit] ?? ''}</td>
                        </tr>)}</tbody>
                    </table>
                </div>}
                {historyResult && (historyPage > 0 || hasNext) && <nav aria-label="실사 이력 페이지" className="flex flex-wrap items-center gap-3">
                    <Button secondary disabled={historyPage === 0 || history.pending} onClick={() => setHistoryPage(value => value - 1)}>이전</Button>
                    <span>{historyPage + 1} 페이지 · 총 {formatInteger(historyResult.totalElements)}건</span>
                    <Button secondary disabled={!hasNext || history.pending} onClick={() => setHistoryPage(value => value + 1)}>다음</Button>
                </nav>}
            </section>}
        </section>
    )
}

/** 재고 충돌의 최신 수량과 변동을 보여주고 사용자가 직접 다시 저장하도록 한다. */
function ConflictPanel({ conflict, saving, onRetry, onReload }) {
    return <section className="space-y-3 rounded-lg border border-amber-300 bg-amber-50 p-4" aria-labelledby="stocktake-conflict-title">
        <h3 id="stocktake-conflict-title" className="font-semibold">실사 중 재고가 변경되었습니다</h3>
        {conflict.loading && <StatusMessage>최신 재고와 변동 내역을 확인하고 있습니다.</StatusMessage>}
        {conflict.error && <><FormError error={conflict.error}/><Button secondary onClick={onReload}>최신 재고 다시 조회</Button></>}
        {conflict.latestStock && <>
            <p>최신 현재고: <strong>{formatInteger(conflict.latestStock.quantity)} {unitLabels[conflict.latestStock.unit] ?? conflict.latestStock.unit}</strong>
                {' '}· 버전 {formatInteger(conflict.latestStock.version)}</p>
            <h4 className="font-semibold">실사 시작 후 재고 변동</h4>
            {conflict.movements.length === 0
                ? <p className="text-sm">조회된 재고 변동이 없습니다.</p>
                : <ul className="divide-y divide-amber-200">{conflict.movements.map(movement => <li key={`${movement.id}-${movement.version}`}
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
