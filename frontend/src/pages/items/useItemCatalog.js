import { useCallback, useEffect, useState } from 'react'
import { getItemStock, listItems } from '../../api/inventoryApi.js'
import { loadChoices } from '../../api/purchaseApi.js'

const batchSize = 6

/** null은 조회 실패, 키가 없으면 조회 중이다. 상세에서 반영한 최신 버전이 목록보다 우선한다. */
function mergeStocks(current, results) {
    const stocks = new Map(current.stocks)
    for (const [id, stock] of results) {
        const previous = stocks.get(id)
        if (previous && (!stock || BigInt(previous.version) > BigInt(stock.version))) continue
        stocks.set(id, stock)
    }
    return { ...current, stocks }
}

/** 전체 활성 품목을 대상으로 필터와 집계를 제공하고, 먼저 받은 현재고부터 화면에 반영한다. */
export function useItemCatalog(storeId, onReadError) {
    const [listing, setListing] = useState({})
    const [source, setSource] = useState({})
    const reload = useCallback(() => setSource({}), [])
    // 회전율이 사라진 품목의 접근 권한을 확인하며 받아 온 전체 목록을 다시 요청하지 않는다.
    const replaceItems = useCallback(items => setSource({ items }), [])

    const updateStock = useCallback(stock => {
        setListing(current => mergeStocks(current, [[String(stock.itemId), stock]]))
    }, [])

    useEffect(() => {
        const controller = new AbortController()
        const { signal } = controller
        setListing({})
        async function load() {
            const all = source.items ?? await loadChoices(options => listItems(storeId, options), { signal })
            if (signal.aborted) return
            // 조회 중 다른 사용자가 품목을 등록해 페이지 경계가 밀려도 같은 품목을 두 번 세지 않는다.
            const items = [...new Map(all.map(item => [String(item.id), item])).values()]
            setListing(current => ({ ...current, items }))
            for (let offset = 0; offset < items.length && !signal.aborted; offset += batchSize) {
                const batch = items.slice(offset, offset + batchSize)
                const results = await Promise.all(batch.map(async item => {
                    const id = String(item.id)
                    try {
                        return [id, await getItemStock(storeId, id, { signal })]
                    } catch (error) {
                        if (!signal.aborted) void onReadError(error)
                        return [id, null]
                    }
                }))
                if (!signal.aborted) setListing(current => mergeStocks(current, results))
            }
        }
        load().catch(error => {
            if (signal.aborted) return
            setListing({ error })
            void onReadError(error, true)
        })
        return () => controller.abort()
    }, [storeId, source, onReadError])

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
            return mergeStocks(next, [[id, { itemId: item.id, unit: item.baseUnit, quantity: 0, version: 0 }]])
        })
    }

    function removeRow(id) {
        setListing(current => ({ ...current, items: current.items?.filter(item => String(item.id) !== id) }))
    }

    return { ...listing, updateStock, saveRow, removeRow, reload, replaceItems }
}
