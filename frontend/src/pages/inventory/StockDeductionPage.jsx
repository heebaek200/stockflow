import { t } from '../../i18n/index.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'
import { useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { cancelSale, correctSale, createIssue, createSale, getItemStock, getSale, listItems, listSales } from '../../api/inventoryApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { formatAmount, unitLabels } from '../items/itemDisplay.js'
import { BalancePreview, EntryActions, EntryCard, EntryLayout, useConfirmEntry } from './EntryLayout.jsx'
import { canRecordInventory, deductionInput } from './inventoryEntry.js'
import { SaleHistory } from './SaleHistory.jsx'
import { IssueHistory } from './IssueHistory.jsx'
import { fetchAllPages } from '../../utils/pagination.js'
import { usePagedList } from '../../hooks/usePagedList.js'

/** 판매와 출고의 공통 입력을 제공하고, 점주에게만 판매 또는 선택 품목의 출고 이력을 제공한다. */
export function StockDeductionPage({ account, storeId, mode }) {
    const isSale = mode === 'sale'
    const isOwner = account?.role === 'OWNER'
    const title = isSale ? t("layoutnavigation.sales") : t("layoutnavigation.stockIssues")
    const canRecord = canRecordInventory(account, storeId)
    const itemsRequest = useMemo(() => createLatestRequest(
        signal => fetchAllPages(paging => listItems(storeId, paging), {}, signal),
        { initialStatus: 'loading', isEmpty: items => items.length === 0 },
    ), [storeId, isSale])
    const itemsState = useSyncExternalStore(itemsRequest.subscribe, itemsRequest.getSnapshot, itemsRequest.getSnapshot)
    const [itemId, setItemId] = useState('')
    const [stockState, setStockState] = useState({ pending: false })
    const [stockRefreshToken, setStockRefreshToken] = useState(0)
    const stockReadRequest = useMemo(() => createLatestRequest(
        signal => getItemStock(storeId, itemId, {signal}),
        {initialStatus: itemId ? 'loading' : 'idle'},
    ), [storeId, itemId, stockRefreshToken])
    const [quantity, setQuantity] = useState('1')
    const [amount, setAmount] = useState('')
    const [amountEdited, setAmountEdited] = useState(false)
    const [loss, setLoss] = useState(false)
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
        const items = itemsState.data ?? []
        setItemId(current => {
            const next = eligibleId(current, items, isSale)
            itemIdRef.current = next
            return next
        })
    }, [itemsState.data, itemsState.status, isSale])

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
    const shortage = Boolean(stock && /^\d+$/.test(quantity) && BigInt(quantity) > BigInt(stock.quantity))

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
        if (!canRecord || save.pending || !selectedItem || !stock || shortage) return
        setSavedMessage('')
        const input = save.validate(() => deductionInput(quantity, isSale ? amount : undefined))
        if (!input) return
        const accepted = await confirm(title, [
            [selectedItem.name, formatAmount(input.quantity, stock.unit)],
            isSale ? [t("stockdeductionpage.actualSalesAmount"), formatAmount(input.amount ?? 0, t("paymentsmoketest.krw"))] : [t("issuehistory.issueType"), loss ? t("issuehistory.wasteOrLoss") : t("issuehistory.consumption")],
            [t("stockdeductionpage.expectedStockAfterSaving"), formatAmount(BigInt(stock.quantity) - BigInt(input.quantity), stock.unit)],
        ])
        if (!accepted) return
        const result = await save.run(() => isSale ? createSale(storeId, { itemId, ...input })
            : createIssue(storeId, { itemId, quantity: input.quantity, loss }))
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
        setSavedMessage(isSale ? t("stockdeductionpage.saleSavedAndCurrentStockUpdated") : t("stockdeductionpage.stockIssueSavedAndCurrentStockUpdated"))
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
            detail={{ state: saleDetail, stocks: saleMutationStocks, canMutate: canRecord,
                cancellation: recentSaleCancellationReason, onClose: () => selectSale(),
                onRetry: () => setSaleDetailReload(value => value + 1), onRefresh: refreshSelectedSale,
                onCorrect: correctSelectedSale, onCancel: cancelSelectedSale }} />
        : <IssueHistory key={itemId} storeId={storeId} item={selectedItem} reload={historyReload} />

    return <EntryLayout title={title} history={isOwner && ownerHistory}>
        <EntryCard title={title} icon={isSale ? 'receipt' : 'outgoing'}>
            {itemsState.pending && <StatusMessage kind="loading">{t("stockdeductionpage.loadingItems")}</StatusMessage>}
            <FormError error={itemsState.error} />
            {!itemsState.pending && !itemsState.error && eligibleItems.length === 0 && (
                <StatusMessage kind="empty">{isSale ? t("stockdeductionpage.noActiveRetailItemsAreAvailableToSell") : t("stockdeductionpage.noActiveItemsAreAvailableForStockIssues")}</StatusMessage>
            )}
            {!canRecord && <StatusMessage>{t("stockdeductionpage.aValidSubscriptionIsRequiredToRecordThis")}</StatusMessage>}
            {eligibleItems.length > 0 && <form className="entry-form" onSubmit={submit}>
                <label className="grid gap-1.5 font-semibold">{t("headernotifications.item")}<select name="itemId" required value={itemId} onChange={changeItem} disabled={save.pending} className="field">
                        {eligibleItems.map(item => <option key={item.id} value={String(item.id)}>
                            <TranslatedItemName option item={item} /> · {unitLabels[item.baseUnit] ?? item.baseUnit}
                        </option>)}
                    </select>
                </label>
                <BalancePreview stock={stock} quantity={quantity} label={title} disabled={save.pending}
                    error={stockState.error} onRefresh={() => setStockRefreshToken(value => value + 1)} />
                <FormError error={stockState.error} />
                <TextField label={title + " " + t("issuehistory.quantity")} suffix={unitLabels[selectedItem?.baseUnit]} placeholder={t("stockdeductionpage.enterQuantity")}
                    name="quantity" type="text" inputMode="numeric" pattern="[0-9]+" required error={save.error?.fields?.quantity}
                    value={quantity} onChange={event => { setQuantity(event.target.value); setSavedMessage(''); save.clearError() }}
                    disabled={save.pending || !canRecord} />
                {isSale ? <div>
                    <TextField label={t("stockdeductionpage.actualSalesAmount")} suffix={t("paymentsmoketest.krw")} name="amount" type="text" inputMode="numeric" pattern="[0-9]+"
                        placeholder={t("stockdeductionpage.leaveBlankForKrw0")} value={amount} error={save.error?.fields?.amount} onChange={event => {
                            setAmount(event.target.value)
                            setAmountEdited(true)
                            setSavedMessage('')
                            save.clearError()
                        }} disabled={save.pending || !canRecord} />
                    <p className="entry-hint">
                        {selectedItem?.defaultSaleUnitPrice != null && <>{t("stockdeductionpage.estimatedAmount") + " "}<strong>{suggestionLabel(selectedItem, quantity)}</strong> · </>}{t("stockdeductionpage.aBlankAmountIsSavedAsKrw0")}</p>
                </div> : <div>
                    <label className="flex items-center gap-2 font-semibold">
                        <input type="checkbox" name="loss" className="size-[18px]" checked={loss}
                            onChange={event => { setLoss(event.target.checked); setSavedMessage(''); save.clearError() }}
                            disabled={save.pending || !canRecord} />{t("stockdeductionpage.recordAsWasteOrLoss")}</label>
                    <p className="entry-hint">{t("stockdeductionpage.ifUncheckedRecordAsConsumption")}</p>
                </div>}
                <FormError error={save.error} />
                {save.error?.code === 'INSUFFICIENT_STOCK' && !shortage &&
                    <Button secondary disabled={stockState.pending} onClick={() => setStockRefreshToken(value => value + 1)}>{t("entrylayout.reloadCurrentStock")}</Button>}
                {savedMessage && <StatusMessage kind="success">{savedMessage}</StatusMessage>}
                {canRecord && <EntryActions title={title} onReset={reset} pending={save.pending}
                    disabled={!stock || shortage || !quantity} />}
            </form>}
        </EntryCard>
    </EntryLayout>
}

/** 현재 선택 품목이 조건에 맞지 않으면 첫 번째 판매 가능 품목을 선택한다. */
function eligibleId(currentId, items, isSale) {
    const candidates = isSale ? items.filter(item => item.itemKind === 'RETAIL') : items
    return candidates.some(item => String(item.id) === currentId) ? currentId : String(candidates[0]?.id ?? '')
}

/** 기본 단가와 양의 정수 수량으로 예상 금액을 계산한다. */
function suggestedAmount(item, quantity) {
    if (item?.defaultSaleUnitPrice == null || !/^\d+$/.test(quantity)) return ''
    try { return (BigInt(item.defaultSaleUnitPrice) * BigInt(quantity)).toString() } catch { return '' }
}

/** 예상 금액은 입력 정밀도를 유지하고 읽기 쉬운 원 단위로 표시한다. */
function suggestionLabel(item, quantity) {
    const amount = suggestedAmount(item, quantity)
    return amount ? formatAmount(amount, t("paymentsmoketest.krw")) : t("stockdeductionpage.calculatedAfterQuantityInput")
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
