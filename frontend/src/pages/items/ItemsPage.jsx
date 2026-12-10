import { useEffect, useState } from 'react'
import { createItem, deleteItem, getItem, getItemStock, listItems, updateItem } from '../../api/inventoryApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { ItemEditorForm } from './ItemEditorForm.jsx'
import {ItemStockPanel} from "./ItemStockPanel.jsx";

const pageSize = 20
const kindLabels = { RETAIL: '판매 품목', INGREDIENT: '원재료' }

/** 점포별 활성 품목과 현재고를 조회하고, 점주의 품목 관리 동작을 연결한다. */
export function ItemsPage({ account, storeId }) {
    const [page, setPage] = useState(0)
    const [reload, setReload] = useState(0)
    const [listing, setListing] = useState({})
    const [selection, setSelection] = useState()
    const [itemDetail, setItemDetail] = useState({})
    const [editor, setEditor] = useState()
    const [saving, setSaving] = useState(false)
    const remove = useRequestState()

    const entitlement = account?.ownerContext?.entitlementState
    const canEdit = account?.role === 'OWNER' && ['ACTIVE', 'NOT_PURCHASED'].includes(entitlement)
    const canDelete = account?.role === 'OWNER' && entitlement === 'ACTIVE'
    const busy = saving || remove.pending

    useEffect(() => {
        let active = true
        setListing({})

        listItems(storeId, { page, size: pageSize }).then(async result => {
            if (!active) return
            setListing({ result })

            // 현재 페이지의 품목만 조회한다. 한 행의 실패가 활성 목록 전체를 지우지 않게 한다.
            const stocks = await Promise.allSettled(result.items.map(item => getItemStock(storeId, item.id)))
            if (active) {
                setListing(current => ({
                    result,
                    stocks: new Map([
                        ...result.items.map((item, index) => [String(item.id), stocks[index]]),
                        ...(current.stocks ?? []),
                    ]),
                }))
            }
        }).catch(error => {
            if (active) setListing({ error })
        })

        // 페이지나 점포가 바뀌면 뒤늦게 도착한 이전 조회 결과를 버린다.
        return () => { active = false }
    }, [storeId, page, reload])

    useEffect(() => {
        let active = true
        if (!selection) return undefined

        setItemDetail({})
        getItem(storeId, selection).then(item => {
            if (active) setItemDetail({ item })
        }).catch(error => {
            if (active) setItemDetail({ error })
        })

        return () => { active = false }
    }, [storeId, selection, reload])

    function selectItem(itemId) {
        if (selection === String(itemId)) return
        setSelection(String(itemId))
        setItemDetail({})
        setEditor(undefined)
        remove.clearError()
    }

    function changePage(nextPage) {
        setPage(nextPage)
        setSelection(undefined)
        setEditor(undefined)
        remove.clearError()
    }

    async function saveItem(values) {
        setSaving(true)
        try {
            const item = editor === 'create'
                ? await createItem(storeId, values)
                : await updateItem(storeId, selection, values)

            // 새 품목은 ID 내림차순 첫 페이지에서 찾을 수 있다.
            if (editor === 'create') setPage(0)
            setSelection(String(item.id))
            setItemDetail({ item })
            setEditor(undefined)
            setReload(current => current + 1)
        } finally {
            setSaving(false)
        }
    }

    async function removeItem() {
        if (!window.confirm('이 품목을 활성 목록에서 삭제하시겠습니까?')) return

        // 삭제 응답은 204라 데이터가 없다. 성공 여부는 요청이 완료됐는지로 구분한다.
        const deleted = await remove.run(async () => {
            await deleteItem(storeId, selection)
            return true
        })
        if (!deleted) return

        const rows = listing.result?.items ?? []
        if (page > 0 && rows.length === 1 && String(rows[0].id) === selection) {
            setPage(page - 1)
        }
        setSelection(undefined)
        setItemDetail({})
        setEditor(undefined)
        setReload(current => current + 1)
    }

    const result = listing.result
    const item = itemDetail.item

    return (
        <section className="space-y-5">
            <h1 className="page-title">품목·현재고</h1>
            {canEdit && <Button disabled={busy} onClick={() => setEditor('create')}>품목 등록</Button>}

            <section className="panel">
                <h2 className="text-xl font-bold">품목과 현재고</h2>
                {!result && !listing.error && <StatusMessage>품목 목록을 불러오는 중입니다.</StatusMessage>}
                {listing.error && <>
                    <FormError error={listing.error} />
                    <Button secondary onClick={() => setReload(current => current + 1)}>다시 조회</Button>
                </>}
                {result && result.items.length === 0 && <StatusMessage>표시할 활성 품목이 없습니다.</StatusMessage>}
                {result && result.items.length > 0 && (
                    <ItemList items={result.items} stocks={listing.stocks} disabled={busy} onSelect={selectItem} />
                )}
                {result && (page > 0 || BigInt(result.totalElements) > BigInt(pageSize)) && (
                    <nav aria-label="품목 목록 페이지" className="flex flex-wrap items-center gap-3">
                        <Button secondary disabled={busy || page === 0} onClick={() => changePage(page - 1)}>이전</Button>
                        <span>{page + 1} 페이지</span>
                        <Button secondary
                                disabled={busy || BigInt(result.totalElements) <= BigInt((page + 1) * pageSize)}
                                onClick={() => changePage(page + 1)}>다음</Button>
                    </nav>
                )}
            </section>

            {selection && !item && !itemDetail.error && <StatusMessage>품목 정보를 불러오는 중입니다.</StatusMessage>}
            {itemDetail.error && <FormError error={itemDetail.error} />}
            {item && (
                <section className="panel">
                    <h2 className="text-xl font-bold">{item.name}</h2>
                    <dl className="grid gap-3 sm:grid-cols-3">
                        <div><dt>품목 유형</dt><dd>{kindLabels[item.itemKind]}</dd></div>
                        <div><dt>기준 단위</dt><dd>{item.baseUnit}</dd></div>
                        <div><dt>기본 판매 단가</dt>
                            <dd>{item.defaultSaleUnitPrice == null ? '미설정' : `${item.defaultSaleUnitPrice}원`}</dd>
                        </div>
                    </dl>
                    <div className="flex flex-wrap gap-3">
                        {canEdit && <Button secondary disabled={busy} onClick={() => setEditor('edit')}>품목 수정</Button>}
                        {canDelete && <Button secondary disabled={busy} onClick={removeItem}>품목 삭제</Button>}
                    </div>
                    <FormError error={remove.error} />
                    <ItemStockPanel key={selection} storeId={storeId} itemId={selection}
                                    canInitialize={canEdit} onStockChanged={stock => {
                        setListing(current => ({
                            ...current,
                            stocks: new Map(current.stocks).set(String(stock.itemId), { status: 'fulfilled', value: stock }),
                        }))
                    }} />
                </section>
            )}

            {canEdit && (editor === 'create' || (editor === 'edit' && item)) && (
                <ItemEditorForm key={editor === 'create' ? 'create' : `edit:${selection}`}
                                item={editor === 'edit' ? item : undefined} onSave={saveItem}
                                onCancel={() => setEditor(undefined)} />
            )}
        </section>
    )
}

/** 활성 품목과 현재고를 표시하고 행의 품목 버튼으로 상세를 선택한다. */
function ItemList({ items, stocks, disabled, onSelect }) {
    return (
        <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
                <thead><tr>
                    <th scope="col" className="px-3 py-2">품목</th>
                    <th scope="col" className="px-3 py-2">현재고</th>
                    <th scope="col" className="px-3 py-2">기준 단위</th>
                </tr></thead>
                <tbody>
                {items.map(item => {
                    const stock = stocks?.get(String(item.id))
                    return (
                        <tr key={item.id} className="border-t border-[#dce4dc]">
                            <td className="px-3 py-2">
                                <button type="button" disabled={disabled} onClick={() => onSelect(item.id)}
                                        className="font-semibold text-[#204d35] underline">{item.name}</button>
                            </td>
                            <td className="px-3 py-2">{stockLabel(stock)}</td>
                            <td className="px-3 py-2">{stock?.value?.unit ?? item.baseUnit}</td>
                        </tr>
                    )
                })}
                </tbody>
            </table>
        </div>
    )
}

/** 실제 현재고 0과 조회 중·실패 상태를 화면에서 구분한다. */
function stockLabel(stock) {
    if (!stock) return '조회 중'
    return stock.status === 'fulfilled' ? String(stock.value.quantity) : '조회 실패'
}