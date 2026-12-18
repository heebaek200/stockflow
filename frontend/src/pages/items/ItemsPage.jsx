import {useCallback, useEffect, useRef, useState} from 'react'
import {createItem, deleteItem, getItem, getItemStock, listItems, updateItem} from '../../api/inventoryApi.js'
import {FormError} from '../../components/forms/FormError.jsx'
import {Button} from '../../components/ui/Button.jsx'
import {StatusMessage} from '../../components/ui/StatusMessage.jsx'
import {useRequestState} from '../../hooks/useRequestState.js'
import {ItemEditorForm} from './ItemEditorForm.jsx'
import {ItemStockPanel} from "./ItemStockPanel.jsx";
import {writeAccessMessage} from '../../api/writeAccess.js'
import {isMaxPage} from '../../utils/pagination.js'

const pageSize = 20
const kindLabels = {RETAIL: '판매 품목', INGREDIENT: '원재료'}

/** 점포별 활성 품목과 현재고를 조회하고, 점주의 품목 관리 동작을 연결한다. */
export function ItemsPage({account, storeId, onApiError}) {
    const [page, setPage] = useState(0)
    const [reload, setReload] = useState(0)
    const [listing, setListing] = useState({})
    const [selection, setSelection] = useState()
    const [itemDetail, setItemDetail] = useState({})
    const [editor, setEditor] = useState()
    const [saving, setSaving] = useState(false)
    const [writeDenied, setWriteDenied] = useState()
    const [draftLocked, setDraftLocked] = useState(false)
    const savingMutation = useRef(false)
    const remove = useRequestState()

    const entitlement = account?.ownerContext?.entitlementState
    const canEdit = !writeDenied && account?.role === 'OWNER' && ['ACTIVE', 'NOT_PURCHASED'].includes(entitlement)
    const canDelete = canEdit && entitlement === 'ACTIVE'
    const busy = saving || remove.pending

    /** 상세에서 조회하거나 저장한 현재고로 목록의 같은 품목 행을 갱신한다. */
    const updateListedStock = useCallback(stock => {
        setListing(current => {
            const stocks = new Map(current.stocks)
            updateStockRow(stocks, String(stock.itemId), {status: 'fulfilled', value: stock})
            return {...current, stocks}
        })
    }, [])

    const accessCheck = useRef(null)

    useEffect(() => {
        const controller = new AbortController()
        accessCheck.current = { pending: null, reported: false, controller }
        return () => {
            accessCheck.current = null
            controller.abort()
        }
    }, [storeId, account?.role])

    /** 점원 조회가 거절되면 공통 화면에 알리고, 품목 404는 점포 접근을 한 번 더 확인한다. */
    const reportItemReadError = useCallback(async (error, fromList = false) => {
        const check = accessCheck.current
        if (account?.role !== 'STAFF' || !onApiError || !check || check.reported) return

        function report(accessError) {
            // 화면을 떠났거나 같은 화면에서 이미 처리한 거절은 다시 전달하지 않는다.
            if (accessCheck.current !== check || check.reported) return
            check.reported = true
            onApiError(accessError)
        }

        if (error?.code === 'ACCESS_DENIED' || error?.code === 'ENTITLEMENT_REQUIRED') {
            report(error)
            return
        }
        if (error?.code !== 'RESOURCE_NOT_FOUND') return
        if (fromList) {
            report(error)
            return
        }

        if (!check.pending) {
            check.pending = listItems(storeId, { page: 0, size: 1, signal: check.controller.signal })
                .finally(() => { check.pending = null })
        }

        try {
            await check.pending
        } catch (probeError) {
            if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(probeError?.code)) {
                report(probeError)
            }
        }
    }, [account?.role, onApiError, storeId])

    useEffect(() => {
        let active = true
        const controller = new AbortController()
        setListing({})

        listItems(storeId, { page, size: pageSize, signal:controller.signal }).then(async result => {
            if (!active) return
            setListing(current => ({...current, result}))

            // 한 행의 조회 실패가 목록 전체나 이미 받은 현재고를 지우지 않게 한다.
            const results = await Promise.allSettled(result.items.map(item =>
                getItemStock(storeId, item.id, { signal: controller.signal }).catch(error => {
                    if (active) void reportItemReadError(error)
                    throw error
                })
            ))
            if (active) {
                setListing(current => {
                    const stocks = new Map(current.stocks)
                    result.items.forEach((item, index) => {
                        updateStockRow(stocks, String(item.id), results[index])
                    })
                    return {...current, result, stocks}
                })
            }
        }).catch(error => {
            if (!active) return
            setListing({error})
            // 목록 요청에는 품목 ID가 없으므로 여기서 발생한 404는 점포 접근 오류다.
            void reportItemReadError(error, true)
        })

        return () => {
            active = false
            controller.abort()
        }
    }, [storeId, page, reload, reportItemReadError])

    useEffect(() => {
        let active = true
        if (!selection) return undefined
        const controller = new AbortController()

        setItemDetail({})
        getItem(storeId, selection, { signal: controller.signal }).then(item => {
            if (active) setItemDetail({ item })
        }).catch(error => {
            if (!active) return
            setItemDetail({error})
            void reportItemReadError(error)
        })

        return () => {
            active = false
            controller.abort()
        }
    }, [storeId, selection, reload, reportItemReadError])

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
        if (savingMutation.current || !canEdit) return
        savingMutation.current = true
        setSaving(true)
        try {
            const item = editor === 'create'
                ? await createItem(storeId, values)
                : await updateItem(storeId, selection, values)

            // 새 품목은 ID 내림차순 첫 페이지에서 찾을 수 있다.
            if (editor === 'create') setPage(0)
            setSelection(String(item.id))
            setItemDetail({item})
            setEditor(undefined)
            setReload(current => current + 1)
        } catch (error) {
            const message = writeAccessMessage(error)
            if (message) setWriteDenied(message)
            if (error?.code === 'ENTITLEMENT_REQUIRED') setDraftLocked(true)
            throw error
        } finally {
            savingMutation.current = false
            setSaving(false)
        }
    }

    async function removeItem() {
        if (!window.confirm('이 품목을 활성 목록에서 삭제하시겠습니까?')) return
        if (savingMutation.current || !canDelete) return

        // 삭제 응답은 204라 데이터가 없다. 성공 여부는 요청이 완료됐는지로 구분한다.
        savingMutation.current = true
        const deleted = await remove.run(async () => {
            try {
                await deleteItem(storeId, selection)
                return true
            } catch (error) {
                const message = writeAccessMessage(error)
                if (message) setWriteDenied(message)
                throw error
            } finally {
                savingMutation.current = false
            }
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
    const keepDraft = account?.role === 'OWNER' && (draftLocked || (!writeDenied && entitlement === 'INACTIVE'))
    const showEditor = (canEdit || keepDraft)
        && (editor === 'create' || (editor === 'edit' && Boolean(item)))

    return (
        <section className="space-y-5">
            <h1 className="page-title">품목·현재고</h1>
            {writeDenied && !showEditor && <StatusMessage error>{writeDenied}</StatusMessage>}
            {canEdit && <Button disabled={busy} onClick={() => setEditor('create')}>품목 등록</Button>}

            <section className="panel">
                <h2 className="text-xl font-bold">품목과 현재고</h2>
                {!result && !listing.error && <StatusMessage>품목 목록을 불러오는 중입니다.</StatusMessage>}
                {listing.error && <>
                    <FormError error={listing.error}/>
                    <Button secondary onClick={() => setReload(current => current + 1)}>다시 조회</Button>
                </>}
                {result && result.items.length === 0 && <StatusMessage>표시할 활성 품목이 없습니다.</StatusMessage>}
                {result && result.items.length > 0 && (
                    <ItemList items={result.items} stocks={listing.stocks} disabled={busy} onSelect={selectItem}/>
                )}
                {result && (page > 0 || BigInt(result.totalElements) > BigInt(pageSize)) && (
                    <nav aria-label="품목 목록 페이지" className="flex flex-wrap items-center gap-3">
                        <Button secondary disabled={busy || page === 0} onClick={() => changePage(page - 1)}>이전</Button>
                        <span>{page + 1} 페이지</span>
                        <Button secondary
                                disabled={busy || isMaxPage(page) || BigInt(result.totalElements) <= BigInt((page + 1) * pageSize)}
                                onClick={() => changePage(page + 1)}>다음</Button>
                    </nav>
                )}
            </section>

            {selection && !item && !itemDetail.error && <StatusMessage>품목 정보를 불러오는 중입니다.</StatusMessage>}
            {itemDetail.error && <FormError error={itemDetail.error}/>}
            {item && (
                <section className="panel">
                    <h2 className="text-xl font-bold">{item.name}</h2>
                    <dl className="grid gap-3 sm:grid-cols-3">
                        <div>
                            <dt>품목 유형</dt>
                            <dd>{kindLabels[item.itemKind]}</dd>
                        </div>
                        <div>
                            <dt>기준 단위</dt>
                            <dd>{item.baseUnit}</dd>
                        </div>
                        <div>
                            <dt>기본 판매 단가</dt>
                            <dd>{item.defaultSaleUnitPrice == null ? '미설정' : `${item.defaultSaleUnitPrice}원`}</dd>
                        </div>
                        {account?.role === 'OWNER' && <>
                            <div>
                                <dt>부족 기준</dt>
                                <dd>{item.shortageThreshold == null ? '미설정' : `${item.shortageThreshold} ${item.baseUnit}`}</dd>
                            </div>
                            <div>
                                <dt>과잉 기준</dt>
                                <dd>{item.overstockThreshold == null ? '미설정' : `${item.overstockThreshold} ${item.baseUnit}`}</dd>
                            </div>
                        </>}
                    </dl>
                    <div className="flex flex-wrap gap-3">
                        {canEdit && <Button secondary disabled={busy} onClick={() => setEditor('edit')}>품목 수정</Button>}
                        {canDelete && <Button secondary disabled={busy} onClick={removeItem}>품목 삭제</Button>}
                    </div>
                    <FormError error={remove.error}/>
                    <ItemStockPanel key={selection} storeId={storeId} itemId={selection}
                                    canInitialize={canEdit} onStockChanged={updateListedStock}
                                    onReadError={reportItemReadError}/>
                </section>
            )}

            {showEditor && (
                <ItemEditorForm key={editor === 'create' ? 'create' : `edit:${selection}`}
                                item={editor === 'edit' ? item : undefined} disabled={!canEdit} onSave={saveItem}
                                disabledMessage={entitlement === 'INACTIVE' ? '이용권이 만료되어 저장할 수 없습니다.' : undefined}
                                onCancel={() => setEditor(undefined)}/>
            )}
        </section>
    )
}

/** 활성 품목과 현재고를 표시하고 행의 품목 버튼으로 상세를 선택한다. */
function ItemList({items, stocks, disabled, onSelect}) {
    return (
        <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
                <thead>
                <tr>
                    <th scope="col" className="px-3 py-2">품목</th>
                    <th scope="col" className="px-3 py-2">현재고</th>
                    <th scope="col" className="px-3 py-2">기준 단위</th>
                </tr>
                </thead>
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

/** 조회 실패보다 성공한 현재고를 우선하고, 성공 결과끼리는 최신 버전을 유지한다. */
function updateStockRow(stocks, itemId, next) {
    const current = stocks.get(itemId)
    if (current?.status === 'fulfilled' && (
        next.status !== 'fulfilled' || BigInt(next.value.version) < BigInt(current.value.version)
    )) return

    stocks.set(itemId, next)
}
