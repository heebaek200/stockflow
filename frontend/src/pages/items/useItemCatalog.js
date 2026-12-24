import { useCallback, useEffect, useMemo, useState, useSyncExternalStore } from 'react'
import { getItemStock, listItems } from '../../api/inventoryApi.js'
import { loadChoices } from '../../api/purchaseApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'

const stockConcurrency = 6

/** null은 조회 실패, 키가 없으면 조회 중이다. 상세에서 반영한 최신 버전이 목록보다 우선한다. */
function mergeStock(current, id, stock, traceId) {
    const previous = current.stocks?.get(id)
    if (previous && (!stock || BigInt(previous.version) > BigInt(stock.version))) return current
    const stocks = new Map(current.stocks).set(id, stock)
    let stockTraceIds = current.stockTraceIds
    if (traceId || stockTraceIds?.has(id)) {
        stockTraceIds = new Map(stockTraceIds)
        if (traceId) stockTraceIds.set(id, traceId)
        else stockTraceIds.delete(id)
    }
    // 최초 응답은 회전율과 독립적으로 표시한다. 이후 상세에서 재고가 바뀐 행만 다시 계산한다.
    if (previous !== undefined && stock && String(previous?.version) !== String(stock.version)) {
        const changedVersions = new Map(current.changedVersions).set(id, stock.version)
        return { ...current, stocks, stockTraceIds, changedVersions }
    }
    return { ...current, stocks, stockTraceIds }
}

/** 전체 활성 품목을 대상으로 필터와 집계를 제공하고, 먼저 받은 현재고부터 화면에 반영한다. */
export function useItemCatalog(storeId, onReadError) {
    const [listing, setListing] = useState({})
    const [source, setSource] = useState({})
    const catalogRequest = useMemo(() => createLatestRequest(
        signal => source.items ?? loadChoices(options => listItems(storeId, options), {signal}),
        {initialStatus: 'loading', isEmpty: items => items.length === 0},
    ), [storeId, source])
    const catalogState = useSyncExternalStore(catalogRequest.subscribe, catalogRequest.getSnapshot, catalogRequest.getSnapshot)
    const reload = useCallback(() => setSource({}), [])
    // 회전율이 사라진 품목의 접근 권한을 확인하며 받아 온 전체 목록을 다시 요청하지 않는다.
    const replaceItems = useCallback(items => setSource({ items }), [])

    const updateStock = useCallback(stock => {
        setListing(current => mergeStock(current, String(stock.itemId), stock))
    }, [])

    useEffect(() => {
        setListing({})
        const stockController = new AbortController()
        const { signal } = stockController
        async function load() {
            await catalogRequest.load()
            const catalog = catalogRequest.getSnapshot()
            if (signal.aborted) return
            if (catalog.status !== 'success' && catalog.status !== 'empty') {
                if (catalog.status === 'error') {
                    setListing({error: catalog.error})
                    void onReadError(catalog.error, true)
                }
                return
            }
            // 조회 중 다른 사용자가 품목을 등록해 페이지 경계가 밀려도 같은 품목을 두 번 세지 않는다.
            const items = [...new Map((catalog.data ?? []).map(item => [String(item.id), item])).values()]
            setListing(current => ({ ...current, items }))
            let next = 0
            /** 한 요청이 끝나면 다른 응답을 기다리지 않고 다음 품목을 맡는다. */
            async function loadStocks() {
                while (!signal.aborted && next < items.length) {
                    const id = String(items[next++].id)
                    let stock = null
                    let traceId
                    try {
                        stock = await getItemStock(storeId, id, {signal})
                    } catch (error) {
                        traceId = error.traceId
                        if (!signal.aborted) void onReadError(error)
                    }
                    if (!signal.aborted) setListing(current => mergeStock(current, id, stock, traceId))
                }
            }
            await Promise.all(Array.from({ length: Math.min(stockConcurrency, items.length) }, loadStocks))
        }
        void load()
        return () => {
            stockController.abort()
            catalogRequest.cancel()
        }
    }, [storeId, source, onReadError, catalogRequest])

    /** 저장 응답으로 이름과 기준을 즉시 갱신하고 불필요한 전체 현재고 재조회를 피한다. */
    function saveRow(item, created) {
        setListing(current => {
            if (!current.items) return current
            const items = [...current.items]
            const id = String(item.id)
            const index = items.findIndex(row => String(row.id) === id)
            if (index === -1) items.unshift(item)
            else items[index] = item
            // 등록 시 0으로 개설되고, 단위 변경은 변동이 없는 품목에만 허용된다.
            const unitChanged = index >= 0 && current.items[index].baseUnit !== item.baseUnit
            const next = { ...current, items }
            if (!created && !unitChanged) return next
            return mergeStock(next, id, { itemId: item.id, unit: item.baseUnit, quantity: 0, version: 0 })
        })
    }

    function removeRow(id) {
        setListing(current => ({ ...current, items: current.items?.filter(item => String(item.id) !== id) }))
    }

    return { ...listing, updateStock, saveRow, removeRow, reload, replaceItems }
}
