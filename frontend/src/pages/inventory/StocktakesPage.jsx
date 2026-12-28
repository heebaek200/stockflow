import { localizedDateTimeFormat, localizedNumberFormat } from "../../i18n/format.js"
import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'
import { useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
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
import { fetchAllPages } from '../../utils/pagination.js'
import { usePagedList } from '../../hooks/usePagedList.js'

const movementLabels = catalog({
    INITIAL_STOCK: fixed("stocktakespage.openingStock"), RECEIPT: fixed("layoutnavigation.goodsReceipts"), SALE: fixed("layoutnavigation.sales"),
    CONSUMPTION_ISSUE: fixed("stocktakespage.consumptionIssue"), OTHER_ISSUE: fixed("stocktakespage.wasteOrLossIssue"),
    STOCKTAKE_ADJUSTMENT: fixed("stocktakespage.stocktakeAdjustment"), CORRECTION: fixed("stocktakespage.correction"), CANCELLATION: fixed("dialogs.cancel"),
})
const dateTime = localizedDateTimeFormat({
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
    const loadHistory = useCallback(({ filters, ...paging }) => listStocktakes(storeId, { ...filters, ...paging }), [storeId])
    const history = usePagedList(loadHistory, { enabled: isOwner })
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
        if (history.error) void onApiError?.(history.error)
    }, [history.error, onApiError])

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
        if (!conflict && !await confirm(t("layoutnavigation.stocktakes"), [
            [t("headernotifications.item"), selectedItem.name],
            [t("stocktakespage.physicalCount"), formatAmount(submittedQuantity, stock.unit)],
            [t("adjustmentform.currentStock"), formatAmount(stock.quantity, stock.unit)],
            [t("entrylayout.adjustmentQuantity"), signedInteger(BigInt(submittedQuantity) - BigInt(stock.quantity)) + unitLabels[stock.unit]],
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
            if (isOwner) history.refresh(0)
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
            setItemIssue(t("stocktakespage.theSelectedItemWasDeletedSoTheStocktakeCannot"))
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
        <EntryHistory title={t("layoutnavigation.stocktakes")} listing={history} page={history.page} onPage={history.setPage} items={catalog.items}
            onSearch={history.setFilters} onRetry={history.retry} empty={t("stocktakespage.noStocktakeRecordsMatchTheCriteria")}
            columns={[t("stocktakespage.physicalCount"), t("issuehistory.type")]}>
            {history.result?.items.map(record => {
                const item = itemById.get(String(record.itemId))
                return <EntryRow key={record.id} item={item} itemId={record.itemId} date={record.countedAt}
                    selected={detail === record} onSelect={() => setDetail(record)}>
                    <td>{formatAmount(record.countedQuantity, item?.baseUnit ?? '')}</td>
                    <td>{t("layoutnavigation.stocktakes")}</td>
                </EntryRow>
            })}
        </EntryHistory>
        {detail && <DetailDialog title={t("stocktakespage.stocktakeDetails")} onClose={() => setDetail(undefined)} fallbackSelector=".entry-filters summary">
            <div className="entry-detail">
                <strong>{itemById.get(String(detail.itemId))?.name ?? t("adjustmentform.item") + detail.itemId}</strong>
                <EntryTime value={detail.countedAt} />
                <dl className="entry-facts">
                    <div><dt>{t("stocktakespage.physicalCount")}</dt><dd>{formatAmount(detail.countedQuantity, itemById.get(String(detail.itemId))?.baseUnit ?? '')}</dd></div>
                    <div><dt>{t("stocktakespage.stockVersionBeforeStocktake")}</dt><dd>{formatAmount(detail.expectedVersion, '')}</dd></div>
                </dl>
            </div>
        </DetailDialog>}
    </>

    return <EntryLayout title={t("layoutnavigation.stocktakes")} history={isOwner && ownerHistory}>
        <EntryCard title={t("layoutnavigation.stocktakes")} icon="list">
            {catalog.pending && <StatusMessage kind="loading">{t("stockdeductionpage.loadingItems")}</StatusMessage>}
            <FormError error={catalog.error} />
            {!catalog.pending && !catalog.error && catalog.items.length === 0
                && <StatusMessage kind="empty">{t("stocktakespage.noActiveItemsAreAvailableForStocktaking")}</StatusMessage>}
            {canRecord && catalog.items.length > 0 && <form className="entry-form" onSubmit={submit}>
                <label className="grid gap-1.5 font-semibold">{t("headernotifications.item")}<select name="itemId" required value={itemId} onChange={changeItem} disabled={saving || catalog.pending}
                        className="field">
                        {!itemId && <option value="">{t("stocktakespage.selectAnItem")}</option>}
                        {catalog.items.map(item => <option key={item.id} value={String(item.id)} disabled={unavailableItemId === String(item.id)}>
                            <TranslatedItemName option item={item} /> · {unitLabels[item.baseUnit] ?? item.baseUnit}{unavailableItemId === String(item.id) ? " " + t("stocktakespage.deleted") : ''}
                        </option>)}
                    </select>
                </label>
                {!itemId && requestedItem != null && <StatusMessage warning>{t("stocktakespage.selectedItemNotFoundSelectTheStocktakeItemAgain")}</StatusMessage>}
                {itemIssue && unavailableItemId === itemId && <StatusMessage error>{itemIssue}</StatusMessage>}
                {itemId && <BalancePreview label={t("layoutnavigation.stocktakes")} quantity={countedQuantity} stock={stock} error={stockError}
                    onRefresh={() => setStockRetry(value => value + 1)} disabled={saving} />}
                <FormError error={stockError} />
                <div>
                    <TextField label={t("stocktakespage.physicalCount")} name="countedQuantity" suffix={unitLabels[selectedItem?.baseUnit]}
                        placeholder={t("stockdeductionpage.enterQuantity")} type="text" inputMode="numeric" pattern="[0-9]+" required value={countedQuantity}
                        disabled={!stock || saving || unavailableItemId === itemId} error={saveError?.fields?.countedQuantity}
                        onChange={event => { setCountedQuantity(event.target.value); setSaveError(undefined); setSaved(undefined) }} />
                    <p className="entry-hint">{t("stocktakespage.stockIsAdjustedByTheDifferenceBetweenThePhysical")}{stock && <>{" " + t("stocktakespage.stockVersion") + " "}{formatInteger(stock.version)}</>}</p>
                </div>
                {saveError?.code !== 'STOCKTAKE_STALE' && <FormError error={saveError} />}
                {saved && <StatusMessage kind="success">{t("stocktakespage.stocktakeSavedPhysicalCount") + " "}{formatInteger(saved.countedQuantity)} {unitLabels[saved.stock.unit]}{t("stocktakespage.currentStock") + " "}{formatInteger(saved.stock.quantity)} {unitLabels[saved.stock.unit]}
                    {' '}({signedInteger(BigInt(saved.stock.quantity) - BigInt(saved.previousStock.quantity))}{" " + t("stocktakespage.adjustment")}</StatusMessage>}
                {conflict && <ConflictPanel conflict={conflict} saving={saving} onRetry={retryWithLatestVersion}
                    onReload={() => loadConflict(itemId, conflict.afterVersion)} />}
                <EntryActions title={t("layoutnavigation.stocktakes")} onReset={reset} pending={saving}
                    disabled={!stock || countedQuantity.trim() === '' || unavailableItemId === itemId || Boolean(conflict)} />
            </form>}
            {!canRecord && <StatusMessage>{t("stocktakespage.onlyOwnersWithAValidSubscriptionOrStaffOf")}</StatusMessage>}
        </EntryCard>
    </EntryLayout>
}

/** 재고 충돌의 최신 수량과 변동을 보여주고 사용자가 직접 다시 저장하도록 한다. */
function ConflictPanel({ conflict, saving, onRetry, onReload }) {
    return <section className="space-y-3 rounded-lg border border-warning-line bg-warning-soft p-4" aria-labelledby="stocktake-conflict-title">
        <h3 id="stocktake-conflict-title" className="font-semibold">{t("stocktakespage.stockChangedDuringStocktake")}</h3>
        {conflict.loading && <StatusMessage kind="loading">{t("stocktakespage.checkingCurrentStockAndMovements")}</StatusMessage>}
        {conflict.error && <><FormError error={conflict.error}/><Button secondary onClick={onReload}>{t("stocktakespage.reloadLatestStock")}</Button></>}
        {conflict.latestStock && <>
            <p>{t("stocktakespage.latestStock") + " "}<strong>{formatInteger(conflict.latestStock.quantity)} {unitLabels[conflict.latestStock.unit] ?? conflict.latestStock.unit}</strong>
                {' '}{t("stocktakespage.version") + " "}{formatInteger(conflict.latestStock.version)}</p>
            <h4 className="font-semibold">{t("stocktakespage.movementsSinceStocktakeStarted")}</h4>
            {conflict.movements.length === 0
                ? <p className="text-sm">{t("stocktakespage.noStockMovementsFound")}</p>
                : <ul className="divide-y divide-warning-line">{conflict.movements.map(movement => <li key={`${movement.id}-${movement.version}`}
                    className="flex flex-wrap justify-between gap-2 py-2 text-sm">
                    <span>{movementLabels[movement.type] ?? movement.type}</span>
                    <time dateTime={movement.occurredAt}>{dateTime.format(new Date(movement.occurredAt))}</time>
                    <span>{signedInteger(movement.quantityDelta)} {unitLabels[conflict.latestStock.unit] ?? conflict.latestStock.unit}</span>
                </li>)}</ul>}
            <p className="text-sm">{t("stocktakespage.yourPhysicalCountIsPreservedSavingWithTheLatest")}</p>
            <Button type="button" disabled={saving} onClick={onRetry}>{t("stocktakespage.saveAgainAfterCheckingLatestStock")}</Button>
        </>}
    </section>
}

/** 활성 품목 전체를 페이지 단위로 조회한다. */
function loadAllItems(storeId, signal) {
    return fetchAllPages(paging => listItems(storeId, paging), {}, signal)
}

/** 큰 정수 응답을 반올림하지 않고 화면에 표시한다. */
function formatInteger(value) {
    return localizedNumberFormat().format(BigInt(value ?? 0))
}

/** 재고 변동량의 부호를 유지해 화면에 표시한다. */
function signedInteger(value) {
    const number = BigInt(value ?? 0)
    return `${number > 0n ? '+' : ''}${localizedNumberFormat().format(number)}`
}
