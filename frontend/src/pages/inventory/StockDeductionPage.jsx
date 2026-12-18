import { useEffect, useMemo, useRef, useState } from 'react'
import { cancelSale, correctSale, createIssue, createSale, getItemStock, getSale, listItems, listSales } from '../../api/inventoryApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { AdjustmentForm } from './AdjustmentForm.jsx'
import { assertAllPagesAccessible, isMaxPage } from '../../utils/pagination.js'

const pageSize = 20
const unitLabels = { EA: '개', G: 'g', ML: 'mL' }
const dateTime = new Intl.DateTimeFormat('ko-KR', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Seoul',
})
const won = new Intl.NumberFormat('ko-KR')

/** 판매와 출고의 공통 입력을 제공하고, 점주에게만 판매 이력을 조회시킨다. */
export function StockDeductionPage({ account, storeId, mode }) {
    const isSale = mode === 'sale'
    const isOwner = account?.role === 'OWNER'
    const canMutateSale = isOwner && account?.ownerContext?.entitlementState === 'ACTIVE'
    const [itemsState, setItemsState] = useState({ pending: true, items: [] })
    const [itemId, setItemId] = useState('')
    const [stockState, setStockState] = useState({ pending: false })
    const [stockRefreshToken, setStockRefreshToken] = useState(0)
    const [quantity, setQuantity] = useState('1')
    const [amount, setAmount] = useState('')
    const [amountEdited, setAmountEdited] = useState(false)
    const [loss, setLoss] = useState(false)
    const [savedMessage, setSavedMessage] = useState('')
    const [historyPage, setHistoryPage] = useState(0)
    const [historyReload, setHistoryReload] = useState(0)
    const [history, setHistory] = useState({})
    const [draftFilters, setDraftFilters] = useState({ fromDate: '', toDate: '', itemId: '' })
    const [filters, setFilters] = useState({ fromDate: '', toDate: '', itemId: '' })
    const [selectedSaleId, setSelectedSaleId] = useState('')
    const [saleDetailReload, setSaleDetailReload] = useState(0)
    const [saleDetail, setSaleDetail] = useState({})
    const [saleMutationStocks, setSaleMutationStocks] = useState([])
    const [recentSaleCancellationReason, setRecentSaleCancellationReason] = useState()
    const selectedSaleIdRef = useRef('')
    const saleDetailRequestRef = useRef(0)
    const saleRefreshControllerRef = useRef()
    const itemIdRef = useRef('')
    const save = useRequestState()

    const eligibleItems = useMemo(() => isSale
        ? itemsState.items.filter(item => item.itemKind === 'RETAIL')
        : itemsState.items, [isSale, itemsState.items])
    const selectedItem = eligibleItems.find(item => String(item.id) === itemId)

    useEffect(() => {
        let active = true
        const controller = new AbortController()
        setItemsState({ pending: true, items: [] })
        loadAllItems(storeId, controller.signal).then(items => {
            if (!active) return
            setItemsState({ items, pending: false })
            setItemId(current => {
                const next = eligibleId(current, items, isSale)
                itemIdRef.current = next
                return next
            })
        }).catch(error => {
            if (active) setItemsState({ error, items: [], pending: false })
        })
        return () => {
            active = false
            controller.abort()
        }
    }, [storeId, isSale])

    useEffect(() => {
        if (!itemId || !selectedItem) {
            setStockState({ pending: false })
            return undefined
        }
        let active = true
        const controller = new AbortController()
        // 재조회와 동시에 이전 변경 응답이 도착할 수 있으므로 최신 버전을 비교 기준으로 보존한다.
        setStockState(current => ({ ...current, pending: true, error: undefined }))
        getItemStock(storeId, itemId, { signal: controller.signal }).then(stock => {
            if (active) setStockState(current => withLatestStock(current, stock))
        }).catch(error => {
            if (active) setStockState(current => ({...current, error, pending: false}))
        })
        return () => {
            active = false
            controller.abort()
        }
    }, [storeId, itemId, selectedItem, stockRefreshToken])

    useEffect(() => {
        if (!isSale || amountEdited) return
        setAmount(suggestedAmount(selectedItem, quantity))
    }, [amountEdited, isSale, quantity, selectedItem])

    useEffect(() => {
        if (!isSale || !isOwner) return undefined

        let active = true
        const controller = new AbortController()
        setHistory({ pending: true })

        listSales(storeId, {
            page: historyPage,
            size: pageSize,
            ...filters,
            signal: controller.signal,
        }).then(result => {
            if (active) setHistory({ result })
        }).catch(error => {
            if (active) setHistory({ error })
        })

        return () => {
            active = false
            controller.abort()
        }
    }, [filters, historyPage, historyReload, isOwner, isSale, storeId])

    useEffect(() => {
        if (!selectedSaleId || !isOwner) return undefined
        const requestId = ++saleDetailRequestRef.current
        let active = true
        const controller = new AbortController()
        setSaleDetail({ pending: true })
        getSale(storeId, selectedSaleId, { signal: controller.signal }).then(result => {
            if (active && requestId === saleDetailRequestRef.current
                && selectedSaleIdRef.current === selectedSaleId) setSaleDetail({ result })
        }).catch(error => {
            if (active && requestId === saleDetailRequestRef.current
                && selectedSaleIdRef.current === selectedSaleId) setSaleDetail({ error })
        })
        return () => {
            active = false
            controller.abort()
            saleRefreshControllerRef.current?.abort()
            saleDetailRequestRef.current += 1
        }
    }, [isOwner, saleDetailReload, selectedSaleId, storeId])

    function changeItem(event) {
        itemIdRef.current = event.target.value
        setItemId(event.target.value)
        setAmountEdited(false)
        setSavedMessage('')
        save.clearError()
    }

    async function submit(event) {
        event.preventDefault()
        if (save.pending || !selectedItem) return
        setSavedMessage('')
        const result = await save.run(() => isSale
            ? createSale(storeId, {
                itemId,
                quantity,
                amount: amount.trim() === '' ? null : amount.trim(),
            })
            : createIssue(storeId, { itemId, quantity, loss }))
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
        setSavedMessage(isSale ? '판매를 저장하고 현재고를 갱신했습니다.' : '출고를 저장하고 현재고를 갱신했습니다.')
        setQuantity('1')
        if (isSale) {
            setAmountEdited(false)
            setHistoryReload(value => value + 1)
        }
    }

    function changeFilters(event) {
        setDraftFilters(current => ({ ...current, [event.target.name]: event.target.value }))
    }

    function applyFilters(event) {
        event.preventDefault()
        selectedSaleIdRef.current = ''
        setSelectedSaleId('')
        setSaleDetail({})
        setHistoryPage(0)
        setFilters({ ...draftFilters })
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
        setHistoryReload(value => value + 1)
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
        setHistoryReload(value => value + 1)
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

    const formError = save.error
    const shortage = formError?.code === 'INSUFFICIENT_STOCK'
    const historyResult = history.result
    const historyFields = history.error?.fields
    const hasNextPage = historyResult && !isMaxPage(historyPage) && BigInt(historyResult.totalElements) > BigInt((historyPage + 1) * pageSize)

    return (
        <section className="space-y-6">
            <div>
                <p className="mb-2 text-sm font-semibold tracking-wide text-[#53745d]">INVENTORY</p>
                <h1 className="page-title">{isSale ? '판매' : '출고'}</h1>
                <p className="mt-2 text-sm text-[#5d6f62]">{isSale
                    ? '품목과 수량을 입력해 판매를 기록합니다.'
                    : '품목과 수량을 입력해 소비 또는 폐기·분실 출고를 기록합니다.'}</p>
            </div>

            <section className="panel" aria-labelledby="deduction-form-title">
                <h2 id="deduction-form-title" className="text-xl font-bold">{isSale ? '판매 등록' : '출고 등록'}</h2>
                {itemsState.pending && <StatusMessage>품목을 불러오는 중입니다.</StatusMessage>}
                {itemsState.error && <FormError error={itemsState.error} />}
                {!itemsState.pending && !itemsState.error && eligibleItems.length === 0 && (
                    <StatusMessage>{isSale ? '판매할 수 있는 활성 판매 품목이 없습니다.' : '출고할 수 있는 활성 품목이 없습니다.'}</StatusMessage>
                )}
                {eligibleItems.length > 0 && <form className="grid gap-4 sm:max-w-xl" onSubmit={submit}>
                    <label className="grid gap-1 text-sm font-semibold">
                        품목
                        <select name="itemId" required value={itemId} onChange={changeItem} disabled={save.pending || itemsState.pending}
                            className="w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5 outline-offset-2 focus-visible:outline-2 focus-visible:outline-[#326047]">
                            {eligibleItems.map(item => <option key={item.id} value={String(item.id)}>{item.name} · {unitLabels[item.baseUnit] ?? item.baseUnit}</option>)}
                        </select>
                    </label>
                    <div className="rounded-lg bg-[#f5f7f3] p-3 text-sm">
                        <span>현재고 </span>
                        <strong>{stockState.pending ? '조회 중' : stockState.error ? '조회 실패' : stockState.stock
                            ? `${formatInteger(stockState.stock.quantity)} ${unitLabels[stockState.stock.unit] ?? stockState.stock.unit}`
                            : '확인할 수 없음'}</strong>
                        {stockState.error && <FormError error={stockState.error} />}
                    </div>
                    <TextField label={`수량 (${unitLabels[selectedItem?.baseUnit] ?? selectedItem?.baseUnit ?? '단위'})`}
                        name="quantity" type="number" inputMode="numeric" min="1" step="1" required
                        value={quantity} onChange={event => { setQuantity(event.target.value); setSavedMessage(''); save.clearError() }} disabled={save.pending} />
                    {isSale && <>
                        <TextField label="실제 판매 금액 (원)" name="amount" type="number" inputMode="numeric" min="0" step="1"
                            value={amount} onChange={event => {
                                setAmount(event.target.value)
                                setAmountEdited(true)
                                setSavedMessage('')
                                save.clearError()
                            }} disabled={save.pending} />
                        {selectedItem?.defaultSaleUnitPrice != null && <p className="text-sm text-[#5d6f62]">
                            기본 단가 기준 예상 금액: <strong>{suggestionLabel(selectedItem, quantity)}</strong>. 직접 수정할 수 있고, 금액을 비우면 0원으로 저장됩니다.
                        </p>}
                        {selectedItem?.defaultSaleUnitPrice == null && <p className="text-sm text-[#5d6f62]">금액을 비우면 0원으로 저장됩니다.</p>}
                    </>}
                    {!isSale && <label className="flex items-center gap-2 text-sm">
                        <input type="checkbox" checked={loss} onChange={event => setLoss(event.target.checked)} disabled={save.pending} />
                        폐기·분실 출고로 기록 (선택하지 않으면 소비 출고)
                    </label>}
                    {shortage && <StatusMessage error>현재고보다 많은 수량을 입력했어요. 수량을 확인해 주세요. 입력 내용은 그대로 유지됩니다.</StatusMessage>}
                    <FormError error={formError} />
                    {savedMessage && <StatusMessage>{savedMessage}</StatusMessage>}
                    <Button type="submit" disabled={save.pending || !selectedItem || stockState.pending}>
                        {save.pending ? '저장 중…' : isSale ? '판매 저장' : '출고 저장'}
                    </Button>
                </form>}
            </section>

            {isSale && isOwner && <section className="panel" aria-labelledby="sales-history-title">
                <div>
                    <h2 id="sales-history-title" className="text-xl font-bold">판매 이력</h2>
                    <p className="mt-1 text-sm text-[#5d6f62]">점주 계정에서만 판매 이력과 상세를 확인할 수 있습니다.</p>
                </div>
                <form className="grid items-start gap-4 sm:grid-cols-2 lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_minmax(0,1fr)_auto]" onSubmit={applyFilters}>
                    <TextField label="기간 시작" name="fromDate" type="date" value={draftFilters.fromDate}
                        onChange={changeFilters} error={historyFields?.fromDate} />
                    <div className="[&>div>p]:whitespace-nowrap">
                        <TextField label="기간 끝" name="toDate" type="date" value={draftFilters.toDate}
                            onChange={changeFilters} error={historyFields?.toDate} />
                    </div>
                    <label className="grid gap-1 text-sm font-semibold">품목
                        <select name="itemId" value={draftFilters.itemId} onChange={changeFilters}
                            aria-invalid={Boolean(historyFields?.itemId)}
                            aria-describedby={historyFields?.itemId ? 'sale-item-filter-error' : undefined}
                            className="w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5">
                            <option value="">전체 품목</option>
                            {itemsState.items.map(item => <option key={item.id} value={String(item.id)}>{item.name}</option>)}
                        </select>
                        {historyFields?.itemId && <span id="sale-item-filter-error" className="font-normal text-[#912f28]">{historyFields.itemId}</span>}
                    </label>
                    <div className="flex items-end"><Button type="submit">조회</Button></div>
                </form>
                {history.pending && <StatusMessage>판매 이력을 불러오는 중입니다.</StatusMessage>}
                {history.error && <><FormError error={history.error} /><Button secondary onClick={() => setHistoryReload(value => value + 1)}>다시 조회</Button></>}
                {historyResult && historyResult.items.length === 0 && <StatusMessage>조건에 맞는 판매 이력이 없습니다.</StatusMessage>}
                {historyResult?.items.length > 0 && <>
                    <div className="overflow-x-auto">
                        <table className="w-full text-left text-sm">
                            <thead><tr className="border-b border-[#dce4dc]">
                                <th scope="col" className="px-3 py-2">판매 시각</th><th scope="col" className="px-3 py-2">품목</th>
                                <th scope="col" className="px-3 py-2">유효 수량</th><th scope="col" className="px-3 py-2">실제 매출</th>
                                <th scope="col" className="px-3 py-2">상세</th>
                            </tr></thead>
                            <tbody>{historyResult.items.map(sale => {
                                const item = itemsState.items.find(value => String(value.id) === String(sale.itemId))
                                return <tr key={sale.id} className="border-b border-[#dce4dc]">
                                    <td className="whitespace-nowrap px-3 py-2">{formatDate(sale.soldAt)}</td>
                                    <td className="px-3 py-2">{item?.name ?? `품목 #${sale.itemId}`}</td>
                                    <td className="px-3 py-2">{formatInteger(sale.effectiveQuantity)} {unitLabels[item?.baseUnit] ?? item?.baseUnit ?? ''}</td>
                                    <td className="whitespace-nowrap px-3 py-2">{formatWon(sale.effectiveAmount)}</td>
                                    <td className="px-3 py-2"><Button secondary onClick={() => {
                                        setSaleMutationStocks([])
                                        selectedSaleIdRef.current = String(sale.id)
                                        setSelectedSaleId(String(sale.id))
                                        setSaleDetailReload(value => value + 1)
                                    }}>상세</Button></td>
                                </tr>
                            })}</tbody>
                        </table>
                    </div>
                    <nav aria-label="판매 이력 페이지" className="flex flex-wrap items-center gap-3">
                        <Button secondary disabled={historyPage === 0 || history.pending} onClick={() => setHistoryPage(value => value - 1)}>이전</Button>
                        <span>{historyPage + 1} 페이지 · 총 {formatInteger(historyResult.totalElements)}건</span>
                        <Button secondary disabled={!hasNextPage || history.pending} onClick={() => setHistoryPage(value => value + 1)}>다음</Button>
                    </nav>
                </>}
                {selectedSaleId && <section className="rounded-xl border border-[#dce4dc] p-4" aria-labelledby="sale-detail-title">
                    <h3 id="sale-detail-title" className="font-bold">판매 상세 #{selectedSaleId}</h3>
                    {saleDetail.pending && <StatusMessage>판매 상세를 불러오는 중입니다.</StatusMessage>}
                    {saleDetail.error && <FormError error={saleDetail.error} />}
                    {saleDetail.result && <dl className="mt-3 grid gap-2 text-sm sm:grid-cols-2">
                        <div><dt className="text-[#5d6f62]">최초 수량</dt><dd>{formatInteger(saleDetail.result.quantity)} {unitLabels[itemsState.items.find(item => String(item.id) === String(saleDetail.result.itemId))?.baseUnit] ?? ''}</dd></div>
                        <div><dt className="text-[#5d6f62]">최초 금액</dt><dd>{formatWon(saleDetail.result.amount)}</dd></div>
                        <div><dt className="text-[#5d6f62]">유효 수량</dt><dd>{formatInteger(saleDetail.result.effectiveQuantity)}</dd></div>
                        <div><dt className="text-[#5d6f62]">유효 금액</dt><dd>{formatWon(saleDetail.result.effectiveAmount)}</dd></div>
                        <div><dt className="text-[#5d6f62]">상태</dt><dd>{saleDetail.result.cancelled ? '취소됨' : '유효'}</dd></div>
                    </dl>}
                    {saleDetail.result?.cancelled && recentSaleCancellationReason?.saleId === String(saleDetail.result.id) && <aside className="mt-3 rounded-xl border border-[#cfe0d2] bg-[#f3f8f3] p-4" aria-label="판매 취소 사유">
                        <div className="flex items-center gap-2">
                            <span aria-hidden="true" className="grid h-8 w-8 place-items-center rounded-full bg-[#dcebdd] text-[#24543a]">✓</span>
                            <div>
                                <h4 className="font-semibold text-[#214a34]">판매 취소 사유</h4>
                                <p className="text-xs text-[#5d6f62]">이번 화면에서 취소가 완료된 사유입니다.</p>
                            </div>
                        </div>
                        <p className="mt-3 whitespace-pre-wrap break-words rounded-lg bg-white/80 px-3 py-2 text-sm text-[#26392d]">{recentSaleCancellationReason.reason}</p>
                    </aside>}
                    {saleMutationStocks.length > 0 && <section aria-label="정정·취소 후 현재고" className="mt-3 rounded-lg bg-[#f5f7f3] p-3">
                        <h4 className="font-semibold">현재고</h4>
                        <ul>{saleMutationStocks.map(stock => <li key={stock.itemId}>
                            {itemsState.items.find(item => String(item.id) === String(stock.itemId))?.name ?? `품목 #${stock.itemId}`}
                            {' · '}{formatInteger(stock.quantity)} {unitLabels[stock.unit] ?? stock.unit}
                        </li>)}</ul>
                    </section>}
                    {saleDetail.result && canMutateSale && !saleDetail.result.cancelled && <div className="mt-4 grid gap-3 lg:grid-cols-2">
                        <AdjustmentForm key={`${saleDetail.result.id}:correction`}
                            title="판매 정정" initialQuantity={saleDetail.result.effectiveQuantity}
                            initialAmount={saleDetail.result.effectiveAmount} includeAmount onSubmit={correctSelectedSale}
                            onRefresh={refreshSelectedSale}/>
                        <AdjustmentForm key={`${saleDetail.result.id}:cancellation`} title="판매 취소"
                            onSubmit={cancelSelectedSale} onRefresh={refreshSelectedSale}/>
                    </div>}
                </section>}
            </section>}
        </section>
    )
}

/** 결과가 여러 페이지면 전부 가져와 선택 목록과 필터의 품목을 완성한다. */
async function loadAllItems(storeId, signal) {
    const first = await listItems(storeId, { page: 0, size: 100, signal })
    assertAllPagesAccessible(first.totalElements, 100)
    const items = [...first.items]
    const pageCount = Math.ceil(Number(first.totalElements) / 100)

    for (let page = 1; page < pageCount; page += 1) {
        const next = await listItems(storeId, { page, size: 100, signal })
        items.push(...next.items)
    }
    return items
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
    return amount ? formatWon(amount) : '수량 입력 후 계산'
}

/** JSON 정수와 큰 정수 문자열을 동일한 숫자처럼 표시한다. */
function formatInteger(value) {
    try { return BigInt(value ?? 0).toLocaleString('ko-KR') } catch { return String(value ?? 0) }
}

function formatWon(value) {
    return `${formatInteger(value)}원`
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

function formatDate(value) {
    const date = new Date(value)
    return Number.isNaN(date.getTime()) ? value : dateTime.format(date)
}
