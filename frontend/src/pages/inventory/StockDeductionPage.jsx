import { useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { cancelSale, checkSaleQuantity, correctSale, createIssue, createSale, getItemStock, getSale, listItems, listSales } from '../../api/inventoryApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { captureRequestScope } from '../../auth/requestScope.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { formatAmount, unitLabels } from '../items/itemDisplay.js'
import { BalancePreview, EntryActions, EntryCard, EntryLayout, useConfirmEntry } from './EntryLayout.jsx'
import { canRecordInventory, deductionInput } from './inventoryEntry.js'
import { AccessErrorNotice, EntitlementNotice } from '../AccessErrorPage.jsx'
import { SaleHistory } from './SaleHistory.jsx'
import { IssueHistory } from './IssueHistory.jsx'
import { fetchAllPages } from '../../utils/pagination.js'
import { usePagedList } from '../../hooks/usePagedList.js'

/** 판매와 출고의 공통 입력을 제공하고, 점주에게만 판매 또는 선택 품목의 출고 이력을 제공한다. */
export function StockDeductionPage({ account, storeId, mode }) {
    const storageKey = `stockflow.deduction-attempt:${account?.role}:${account?.accountId}:${storeId}:${mode}`

    return <StockDeductionForm key={storageKey} {...{ account, storeId, mode, storageKey }} />
}

function StockDeductionForm({ account, storeId, mode, storageKey }) {
    const [unknownSave, setUnknownSave] = useState(() => readPendingAttempt(storageKey))
    const isSale = mode === 'sale'
    const isOwner = account?.role === 'OWNER'
    const title = isSale ? '판매' : '출고'
    const [writeDenied, setWriteDenied] = useState()
    const canRecord = canRecordInventory(account, storeId) && !writeDenied
    const itemsRequest = useMemo(() => createLatestRequest(
        signal => fetchAllPages(paging => listItems(storeId, paging), {}, signal),
        { initialStatus: 'loading', isEmpty: items => items.length === 0 },
    ), [storeId, isSale])
    const itemsState = useSyncExternalStore(itemsRequest.subscribe, itemsRequest.getSnapshot, itemsRequest.getSnapshot)
    const [itemId, setItemId] = useState(unknownSave?.body.itemId ?? '')
    const [stockState, setStockState] = useState({ pending: false })
    const [stockRefreshToken, setStockRefreshToken] = useState(0)
    const stockReadRequest = useMemo(() => createLatestRequest(
        signal => getItemStock(storeId, itemId, {signal}),
        {initialStatus: itemId ? 'loading' : 'idle'},
    ), [storeId, itemId, stockRefreshToken])
    const [quantity, setQuantity] = useState(unknownSave?.body.quantity ?? '1')
    const [amount, setAmount] = useState(unknownSave?.body.amount ?? '')
    const [amountEdited, setAmountEdited] = useState(Boolean(unknownSave))
    const [loss, setLoss] = useState(unknownSave?.body.loss ?? false)
    const [savedMessage, setSavedMessage] = useState('')
    const [historyReload, setHistoryReload] = useState(0)
    const [selectedSaleId, setSelectedSaleId] = useState('')
    const [saleDetailReload, setSaleDetailReload] = useState(0)
    const [saleDetail, setSaleDetail] = useState({})
    const loadHistory = useCallback(({ filters, ...paging }) => listSales(storeId, { ...filters, ...paging }), [storeId])
    const history = usePagedList(loadHistory, { enabled: isSale && isOwner })
    const saleDetailReadRequest = useMemo(() => createLatestRequest(
        signal => getSale(storeId, selectedSaleId, {signal}),
        {initialStatus: selectedSaleId && isOwner ? 'loading' : 'idle'},
    ), [isOwner, saleDetailReload, selectedSaleId, storeId])
    const [saleMutationStocks, setSaleMutationStocks] = useState([])
    const [recentSaleCancellationReason, setRecentSaleCancellationReason] = useState()
    const selectedSaleIdRef = useRef('')
    const saleDetailRequestRef = useRef(0)
    const saleRefreshControllerRef = useRef()
    const itemIdRef = useRef('')
    const save = useRequestState()
    const inputLocked = save.pending || Boolean(unknownSave)
    const confirm = useConfirmEntry(`${storeId}:${mode}:${itemId}:${canRecord}`)

    const eligibleItems = useMemo(() => {
        const items = itemsState.data ?? []
        return isSale ? items.filter(item => item.itemKind === 'RETAIL') : items
    }, [isSale, itemsState.data])
    const selectedItem = eligibleItems.find(item => String(item.id) === itemId)

    useEffect(() => {
        void itemsRequest.load()
        return itemsRequest.cancel
    }, [itemsRequest])

    useEffect(() => {
        if (itemsState.status !== 'success' && itemsState.status !== 'empty') return
        setItemId(current => {
            const next = unknownSave?.body.itemId ?? (current || String(eligibleItems[0]?.id ?? ''))
            itemIdRef.current = next
            return next
        })
    }, [eligibleItems, itemsState.status, unknownSave])

    useEffect(() => {
        if (!itemId || !selectedItem) {
            setStockState({ pending: false })
            return undefined
        }
        // 재조회와 동시에 이전 변경 응답이 도착할 수 있으므로 최신 버전을 비교 기준으로 보존한다.
        setStockState(current => ({ ...current, pending: true, error: undefined }))
        void stockReadRequest.load().then(() => {
            const state = stockReadRequest.getSnapshot()
            if (state.status === 'success') setStockState(current => withLatestStock(current, state.data))
            else if (state.status === 'error') setStockState(current => ({...current, error: state.error, pending: false}))
        })
        return stockReadRequest.cancel
    }, [storeId, itemId, selectedItem, stockReadRequest])

    useEffect(() => {
        if (!isSale || amountEdited) return
        setAmount(suggestedAmount(selectedItem, quantity))
    }, [amountEdited, isSale, quantity, selectedItem])

    useEffect(() => {
        if (!selectedSaleId || !isOwner) return undefined
        setSaleDetail({ pending: true })
        void saleDetailReadRequest.load().then(() => {
            const state = saleDetailReadRequest.getSnapshot()
            if (selectedSaleIdRef.current !== selectedSaleId) return
            if (state.status === 'success') setSaleDetail({result: state.data})
            else if (state.status === 'error') setSaleDetail({error: state.error})
        })
        return () => {
            saleDetailReadRequest.cancel()
            saleRefreshControllerRef.current?.abort()
            saleDetailRequestRef.current += 1
        }
    }, [isOwner, saleDetailReadRequest, selectedSaleId])

    function changeItem(event) {
        itemIdRef.current = event.target.value
        setItemId(event.target.value)
        setStockState({ pending: true })
        setAmountEdited(false)
        setSavedMessage('')
        save.clearError()
    }

    const stock = !stockState.error && !stockState.pending && String(stockState.stock?.itemId) === itemId
        ? stockState.stock : undefined
    const emptyStock = !unknownSave && Boolean(stock && BigInt(stock.quantity) === 0n)
    const shortage = !unknownSave && !emptyStock && Boolean(stock && /^\d+$/.test(quantity) && BigInt(quantity) > BigInt(stock.quantity))

    function reset() {
        setQuantity('1')
        setAmountEdited(false)
        setLoss(false)
        setSavedMessage('')
        save.clearError()
    }

    /** 확인한 수량과 금액을 그대로 전송하고, 거절된 입력은 다음 시도를 위해 유지한다. */
    async function submit(event) {
        event.preventDefault()
        if (!canRecord || save.pending || unknownSave || !selectedItem || !stock || emptyStock || shortage) return
        setSavedMessage('')
        const input = save.validate(() => deductionInput(quantity, isSale ? amount : undefined))
        if (!input) return
        const current = BigInt(stock.quantity)
        const deducted = BigInt(input.quantity)
        const remaining = current - deducted
        const summary = [
            [selectedItem.name, formatAmount(input.quantity, stock.unit)],
            isSale ? ['실제 판매 금액', formatAmount(input.amount ?? 0, '원')] : ['출고 구분', loss ? '폐기·분실' : '소비'],
            ['저장 후 예상 재고', formatAmount(remaining, stock.unit)],
        ]
        const options = {}

        if (isSale && stock.unit === 'EA' && deducted >= 10n) {
            const isCurrent = captureRequestScope()

            const result = await save.run(async () => {
                try {
                    return await checkSaleQuantity(storeId, {
                        itemId,
                        quantity: input.quantity,
                    })
                } catch (error) {
                    if (!isCurrent() || error?.code === 'REQUEST_ABORTED') return

                    if (['ENTITLEMENT_REQUIRED', 'ACCESS_DENIED'].includes(error?.code)) {
                        setWriteDenied(error)
                        return
                    }

                    if (error?.status === 0 || error?.status >= 500
                        || error?.code === 'INVALID_RESPONSE') {
                        return {unavailable: true}
                    }

                    throw error
                }
            })

            if (!result || !isCurrent() || itemIdRef.current !== itemId) return

            if (result.unavailable) {
                options.warning = '평소 판매량을 비교할 수 없습니다. 입력한 수량을 확인해 주세요.'
            } else if (result.warning) {
                options.warning = '평소보다 많은 판매 수량이 입력되었습니다. 입력한 수량이 맞는지 확인해 주세요.'
                options.cancelLabel = '수량 수정'
                options.confirmLabel = '그대로 저장'

                if (isOwner) {
                    const median = Number(result.medianQuantity).toLocaleString('ko-KR', {
                        maximumFractionDigits: 1,
                    })

                    summary.push(
                        ['평소 판매량', `${median}개`],
                        ['평소 대비', `${result.multiple}배`],
                    )
                }
            }
        }

        if (!isSale && loss && deducted * 2n >= current) {
            const rate = Number((deducted * 1000n + current / 2n) / current) / 10
            summary.push(
                ['현재고', formatAmount(current, stock.unit)],
                ['재고 감소율', rate + '%'],
            )
            options.warning = remaining === 0n
                ? '현재고가 모두 소진됩니다. 입력한 수량이 맞는지 확인해 주세요.'
                : '현재고의 상당량을 폐기·분실 처리합니다.'
            options.cancelLabel = '수량 수정'
            options.confirmLabel = '그대로 저장'
        }

        if (!await confirm(title, summary, options)) return
        const body = isSale
            ? { itemId, ...input }
            : { itemId, quantity: input.quantity, loss }

        await submitAttempt({ key: crypto.randomUUID(), body })
    }

    async function submitAttempt(attempt) {
        if (!canRecord || save.pending) return

        const result = await save.run(async () => {
            sessionStorage.setItem(storageKey, JSON.stringify(attempt))

            try {
                const created = isSale
                    ? await createSale(storeId, attempt.body, attempt.key)
                    : await createIssue(storeId, attempt.body, attempt.key)

                if (created?.id == null || !created.stock) {
                    throw new Error('저장 결과를 확인할 수 없습니다.')
                }

                sessionStorage.removeItem(storageKey)
                setUnknownSave(undefined)
                return created
            } catch (error) {
                if (['ENTITLEMENT_REQUIRED', 'ACCESS_DENIED'].includes(error?.code)) {
                    setWriteDenied(error)
                }
                const missing = error?.status === 404 && error.code === 'RESOURCE_NOT_FOUND'
                const catalog = missing ? await itemsRequest.load() : undefined
                const removed = Array.isArray(catalog?.data)
                    && !catalog.data.some(item => String(item.id) === attempt.body.itemId)
                const rejected = removed || error?.code === 'VALIDATION_FAILED'
                    || error?.code === 'INSUFFICIENT_STOCK'
                    || (!unknownSave && error?.status >= 400
                        && error.status < 500 && error.status !== 408)

                if (rejected) {
                    sessionStorage.removeItem(storageKey)
                    setUnknownSave(undefined)
                } else {
                    setUnknownSave(attempt)
                }

                throw error
            }
        })
        if (!result) return

        if (result.stock && String(result.stock.itemId) === itemIdRef.current) {
            setStockState(current => withLatestStock(current, result.stock))
        }
        if (isSale && result.stock) {
            // 저장 응답은 이전 상세 선택에 속할 수 있으므로 현재 상세의 재고 항목만 갱신한다.
            setSaleMutationStocks(current => current.map(stock =>
                String(stock.itemId) === String(result.stock.itemId)
                    && isStockAtLeastAsNew(result.stock, stock) ? result.stock : stock))
        }
        reset()
        if (unknownSave) setStockRefreshToken(value => value + 1)
        setSavedMessage(unknownSave
            ? `${title} 저장을 확인했습니다.`
            : `${title}를 저장하고 현재고를 갱신했습니다.`)
        if (isSale) history.refresh(0)
        else setHistoryReload(value => value + 1)
    }

    function selectSale(id = '') {
        selectedSaleIdRef.current = id
        setSelectedSaleId(id)
        setSaleDetail({})
        setSaleMutationStocks([])
    }

    function applyFilters(next) {
        selectSale()
        history.setFilters(next)
    }

    async function refreshSaleAfterMutation(saleId, result) {
        const stocks = result.stocks ?? []
        if (selectedSaleIdRef.current === String(saleId)) {
            saleDetailRequestRef.current += 1
            setSaleMutationStocks(current => mergeLatestStocks(current, stocks))
            setSaleDetailReload(value => value + 1)
        }
        const selectedStock = stocks.find(stock => String(stock.itemId) === itemIdRef.current)
        if (selectedStock) setStockState(current => withLatestStock(current, selectedStock))
        setStockRefreshToken(value => value + 1)
        history.refresh()
    }

    async function refreshSelectedSale() {
        const saleId = selectedSaleIdRef.current
        if (!saleId) return
        const requestId = ++saleDetailRequestRef.current
        const itemId = saleDetail.result?.itemId
        saleRefreshControllerRef.current?.abort()
        const controller = new AbortController()
        saleRefreshControllerRef.current = controller
        let result
        let stock
        try {
            [result, stock] = await Promise.all([
                getSale(storeId, saleId, { signal: controller.signal }),
                getItemStock(storeId, itemId, { signal: controller.signal }),
            ])
        } catch (error) {
            if (controller.signal.aborted) return
            throw error
        } finally {
            if (saleRefreshControllerRef.current === controller) {
                saleRefreshControllerRef.current = undefined
            }
        }
        if (selectedSaleIdRef.current !== saleId || saleDetailRequestRef.current !== requestId) return
        setSaleDetail({result})
        setSaleMutationStocks(current => mergeLatestStocks(current, [stock]))
        if (String(itemId) === itemIdRef.current) setStockState(current => withLatestStock(current, stock))
        history.refresh()
    }

    async function correctSelectedSale(body) {
        const saleId = selectedSaleIdRef.current
        const result = await correctSale(storeId, saleId, body)
        await refreshSaleAfterMutation(saleId, result)
        return {quantity: body.quantity, amount: body.amount}
    }

    async function cancelSelectedSale(body) {
        const saleId = selectedSaleIdRef.current
        const result = await cancelSale(storeId, saleId, body)
        setRecentSaleCancellationReason({saleId: String(saleId), reason: body.reason})
        await refreshSaleAfterMutation(saleId, result)
    }

    const ownerHistory = isSale
        ? <SaleHistory items={itemsState.data ?? []} listing={history} page={history.page} onPage={history.setPage}
            onSearch={applyFilters} onRetry={history.retry}
            selectedId={selectedSaleId} onSelect={selectSale}
            detail={{ account, state: saleDetail, stocks: saleMutationStocks, canMutate: canRecord,
                cancellation: recentSaleCancellationReason, onClose: () => selectSale(),
                onRetry: () => setSaleDetailReload(value => value + 1), onRefresh: refreshSelectedSale,
                onCorrect: correctSelectedSale, onCancel: cancelSelectedSale }} />
        : <IssueHistory key={itemId} storeId={storeId} item={selectedItem} reload={historyReload} />

    return <EntryLayout title={title} history={isOwner && ownerHistory}>
        <EntryCard title={title} icon={isSale ? 'receipt' : 'outgoing'}>
            {itemsState.pending && <StatusMessage kind="loading">품목을 불러오는 중입니다.</StatusMessage>}
            <FormError error={itemsState.error} />
            {itemsState.error && (
                <Button secondary onClick={() => itemsRequest.load()}>품목 다시 조회</Button>
            )}
            {!itemsState.pending && !itemsState.error && eligibleItems.length === 0 && (
                <StatusMessage kind="empty">{isSale ? '판매할 수 있는 활성 판매 품목이 없습니다.' : '출고할 수 있는 활성 품목이 없습니다.'}</StatusMessage>
            )}
            {writeDenied?.code === 'ENTITLEMENT_REQUIRED' && <EntitlementNotice account={account} expired error={writeDenied} />}
            {writeDenied?.code === 'ACCESS_DENIED' && <AccessErrorNotice error={writeDenied} account={account} />}
            {!writeDenied && !canRecord && account?.role === 'OWNER'
                ? <EntitlementNotice account={account} expired={account.ownerContext?.entitlementState === 'INACTIVE'} />
                : !writeDenied && !canRecord && account?.entitlementActive === false
                    ? <EntitlementNotice account={account} />
                    : !writeDenied && !canRecord && <AccessErrorNotice error={{ code: 'ACCESS_DENIED' }} account={account} />}
            {!writeDenied && <FormError error={save.error} />}
            {savedMessage && <StatusMessage kind="success">{savedMessage}</StatusMessage>}
            {unknownSave && (
                <div className="grid gap-3">
                    <StatusMessage warning>
                        {title} 저장 결과를 확인하지 못했습니다.
                        중복 반영을 방지하기 위해 같은 요청으로 다시 확인해 주세요.
                    </StatusMessage>
                    <Button
                        disabled={save.pending || !canRecord || itemsState.pending || Boolean(itemsState.error)}
                        onClick={() => submitAttempt(unknownSave)}
                    >
                        {save.pending ? '확인 중…' : '같은 요청 다시 확인'}
                    </Button>
                </div>
            )}
            {(eligibleItems.length > 0 || unknownSave) && <form className="entry-form" onSubmit={submit}>

                <label className="grid gap-1.5 font-semibold">품목
                    <select name="itemId" required value={itemId} onChange={changeItem} disabled={inputLocked} className="field">
                        {itemId && !selectedItem && (
                            <option value={itemId} disabled>선택할 수 없는 품목 · #{itemId}</option>
                        )}
                        {eligibleItems.map(item => <option key={item.id} value={String(item.id)}>
                            {item.name} · {unitLabels[item.baseUnit] ?? item.baseUnit}
                        </option>)}
                    </select>
                </label>
                {emptyStock ? (
                    <div className="grid gap-2" role="alert">
                        <strong className="text-danger">현재고가 없습니다.</strong>
                        <p className="text-sm text-muted">
                            재고가 0이므로 {title}할 수 없습니다.
                            입고 기록이 누락됐다면 실입고를 등록하고,
                            실제 수량과 기록이 다르면 재고 실사를 진행해 주세요.
                        </p>
                        <Button secondary disabled={inputLocked}
                            onClick={() => setStockRefreshToken(value => value + 1)}>
                            현재고 다시 조회
                        </Button>
                    </div>
                ) : (
                    <BalancePreview stock={stock} quantity={quantity} label={title} disabled={inputLocked}
                        unconfirmed={Boolean(unknownSave)}
                        error={stockState.error} onRefresh={() => setStockRefreshToken(value => value + 1)} />
                )}
                <FormError error={stockState.error} />
                <TextField label={title + ' 수량'} suffix={unitLabels[selectedItem?.baseUnit]} placeholder="수량 입력"
                    name="quantity" type="text" inputMode="numeric" pattern="[0-9]+" required error={save.error?.fields?.quantity}
                    value={quantity} onChange={event => { setQuantity(event.target.value); setSavedMessage(''); save.clearError() }}
                    disabled={inputLocked || !canRecord} />
                {isSale ? <div>
                    <TextField label="실제 판매 금액" suffix="원" name="amount" type="text" inputMode="numeric" pattern="[0-9]+"
                        placeholder="비워 두면 0원" value={amount} error={save.error?.fields?.amount} onChange={event => {
                            setAmount(event.target.value)
                            setAmountEdited(true)
                            setSavedMessage('')
                            save.clearError()
                        }} disabled={inputLocked || !canRecord} />
                    <p className="entry-hint">
                        {selectedItem?.defaultSaleUnitPrice != null && <>예상 금액 <strong>{suggestionLabel(selectedItem, quantity)}</strong> · </>}
                        금액을 비우면 0원으로 저장됩니다.
                    </p>
                </div> : <div>
                    <label className="flex items-center gap-2 font-semibold">
                        <input type="checkbox" name="loss" className="size-[18px]" checked={loss}
                            onChange={event => { setLoss(event.target.checked); setSavedMessage(''); save.clearError() }}
                            disabled={inputLocked || !canRecord} />
                        폐기·분실 출고로 기록
                    </label>
                    <p className="entry-hint">체크하지 않으면 소비 출고로 기록합니다.</p>
                </div>}
                {save.error?.code === 'INSUFFICIENT_STOCK' && !shortage && !emptyStock &&
                    <Button secondary disabled={stockState.pending} onClick={() => setStockRefreshToken(value => value + 1)}>현재고 다시 조회</Button>}
                {canRecord && !unknownSave && <EntryActions title={title} onReset={reset} pending={save.pending}
                    disabled={!selectedItem || !stock || emptyStock || shortage || !quantity} />}
            </form>}
        </EntryCard>
    </EntryLayout>
}

function readPendingAttempt(storageKey) {
    try {
        const attempt = JSON.parse(sessionStorage.getItem(storageKey))
        return typeof attempt?.key === 'string'
            && typeof attempt.body?.itemId === 'string'
            && typeof attempt.body?.quantity === 'string'
            ? attempt : undefined
    } catch {
        return undefined
    }
}

/** 기본 단가와 양의 정수 수량으로 예상 금액을 계산한다. */
function suggestedAmount(item, quantity) {
    if (item?.defaultSaleUnitPrice == null || !/^\d+$/.test(quantity)) return ''
    try { return (BigInt(item.defaultSaleUnitPrice) * BigInt(quantity)).toString() } catch { return '' }
}

/** 예상 금액은 입력 정밀도를 유지하고 읽기 쉬운 원 단위로 표시한다. */
function suggestionLabel(item, quantity) {
    const amount = suggestedAmount(item, quantity)
    return amount ? formatAmount(amount, '원') : '수량 입력 후 계산'
}

/** 같은 품목의 재고는 version이 같거나 더 큰 응답만 화면에 반영한다. */
function isStockAtLeastAsNew(next, current) {
    if (current?.version == null || next?.version == null) return true
    try { return BigInt(next.version) >= BigInt(current.version) } catch { return true }
}

/** 등록 폼의 현재고를 더 최신이거나 같은 버전의 응답으로만 교체한다. */
function withLatestStock(current, stock) {
    if (String(current.stock?.itemId ?? '') === String(stock.itemId)
        && !isStockAtLeastAsNew(stock, current.stock)) return {...current, pending: false}
    return {stock, pending: false}
}

/** 상세 현재고 목록에서도 품목별 버전을 비교해 오래된 응답을 버린다. */
function mergeLatestStocks(current, incoming) {
    const byId = new Map(current.map(stock => [String(stock.itemId), stock]))
    for (const stock of incoming) {
        const previous = byId.get(String(stock.itemId))
        if (!previous || isStockAtLeastAsNew(stock, previous)) byId.set(String(stock.itemId), stock)
    }
    return [...byId.values()]
}
