import {useCallback, useEffect, useRef, useState} from 'react'
import {getItemStock, listItems} from '../../api/inventoryApi.js'
import {cancelReceipt, correctReceiptLine, createReceipt, getReceipt, listReceipts} from '../../api/receiptApi.js'
import {FormError} from '../../components/forms/FormError.jsx'
import {Button} from '../../components/ui/Button.jsx'
import {StatusMessage} from '../../components/ui/StatusMessage.jsx'
import {AccessErrorPage} from '../AccessErrorPage.jsx'
import {ReceiptCreateForm} from './ReceiptCreateForm.jsx'
import {ReceiptHistory} from './ReceiptHistory.jsx'
import {assertAllPagesAccessible} from '../../utils/pagination.js'

const pageSize = 20
const catalogPageSize = 100
const accessCodes = ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND']

/** 점포의 실입고 등록과 이력 조회를 연결하고, 조회 범위와 등록 권한을 구분한다. */
export function ReceiptsPage({account, storeId, onApiError}) {
    const attemptStorageKey = `stockflow.receipt-attempt:${account?.role}:${account?.accountId}:${storeId}`
    const [query, setQuery] = useState({page: 0, filters: {}})
    const [listing, setListing] = useState({loading: true})
    const [selected, setSelected] = useState()
    const [detail, setDetail] = useState({})
    const [catalog, setCatalog] = useState({loading: true})
    const [catalogRetry, setCatalogRetry] = useState(0)
    const [createdStocks, setCreatedStocks] = useState()
    const [stockMessage, setStockMessage] = useState('')
    const [mutationStocks, setMutationStocks] = useState([])
    const [recentRevisionReason, setRecentRevisionReason] = useState()
    const [stockRefreshToken, setStockRefreshToken] = useState(0)
    const [unknownSave, setUnknownSave] = useState(() => readPendingAttempt(attemptStorageKey))
    const [retryError, setRetryError] = useState()
    const [createFormKey, setCreateFormKey] = useState(0)
    const accessCheck = useRef(null)
    const saving = useRef(false)
    const selectedReceiptIdRef = useRef('')
    const receiptDetailRequestRef = useRef(0)
    const receiptRefreshControllerRef = useRef()

    const canCreate = account?.role === 'OWNER'
        ? account.ownerContext?.entitlementState === 'ACTIVE'
        : account?.role === 'STAFF' && account.entitlementActive === true
        && String(account.staffContext?.storeId ?? '') === String(storeId)
    const canCorrect = (account?.role === 'OWNER' && account.ownerContext?.entitlementState === 'ACTIVE')
        || (account?.role === 'STAFF' && account.entitlementActive === true
            && account.staffContext?.canCorrectReceipt === true
            && String(account.staffContext?.storeId ?? '') === String(storeId))
    const canCancel = account?.role === 'OWNER' && account.ownerContext?.entitlementState === 'ACTIVE'
    // 품목 목록이 도착해 입력 폼을 표시할 수 있을 때만 재확인을 허용한다.
    const showCreateForm = canCreate && Boolean(catalog.items)

    useEffect(() => {
        const controller = new AbortController()
        accessCheck.current = {pending: null, reported: false, controller}
        return () => {
            accessCheck.current = null
            controller.abort()
        }
    }, [storeId])

    /** 개별 기록의 404는 점포 목록 조회로 확인한 뒤 공통 오류 화면에 전달한다. */
    const reportReadError = useCallback(async (error, fromList = false) => {
        const check = accessCheck.current
        if (account?.role !== 'STAFF' || !onApiError || !check || check.reported
            || !accessCodes.includes(error?.code)) return

        function report(accessError) {
            // 이전 점포나 이미 처리한 거절로 현재 화면을 다시 전환하지 않는다.
            if (accessCheck.current !== check || check.reported) return
            check.reported = true
            onApiError(accessError)
        }

        if (error.code !== 'RESOURCE_NOT_FOUND' || fromList) {
            report(error)
            return
        }

        // 같은 점포의 목록이 열리면 개별 기록 또는 품목의 오류로 유지한다.
        if (!check.pending) {
            check.pending = listReceipts(storeId, {page: 0, size: 1, signal: check.controller.signal})
                .finally(() => {
                    check.pending = null
                })
        }

        try {
            await check.pending
        } catch (probeError) {
            if (accessCodes.includes(probeError?.code)) report(probeError)
        }
    }, [account?.role, onApiError, storeId])

    useEffect(() => {
        let active = true
        const controller = new AbortController()
        setCatalog({loading: true})

        async function loadCatalog() {
            const items = []

            try {
                // 첫 페이지를 넘는 활성 품목도 등록과 필터에서 선택할 수 있게 한다.
                for (let page = 0; active; page += 1) {
                    const result = await listItems(storeId, {page, size: catalogPageSize, signal: controller.signal})
                    if (!active) return
                    assertAllPagesAccessible(result.totalElements, catalogPageSize)
                    items.push(...result.items)

                    if (result.items.length === 0
                        || BigInt(page + 1) * BigInt(catalogPageSize) >= BigInt(result.totalElements)) {
                        setCatalog({items})
                        return
                    }
                }
            } catch (error) {
                if (!active) return
                setCatalog({error})
                void reportReadError(error, true)
            }
        }

        void loadCatalog()
        return () => {
            active = false
            controller.abort()
        }
    }, [storeId, catalogRetry, reportReadError])

    useEffect(() => {
        let active = true
        const controller = new AbortController()
        setListing({loading: true})

        listReceipts(storeId, {...query.filters, page: query.page, size: pageSize, signal: controller.signal}).then(result => {
            if (active) setListing({result})
        }).catch(error => {
            if (!active) return
            setListing({error})
            void reportReadError(error, true)
        })

        // 필터나 페이지를 바꾼 후 도착한 이전 결과는 표시하지 않는다.
        return () => {
            active = false
            controller.abort()
        }
    }, [storeId, query, reportReadError])

    useEffect(() => {
        if (!selected) {
            receiptDetailRequestRef.current += 1
            setDetail({})
            return undefined
        }

        const requestId = ++receiptDetailRequestRef.current
        let active = true
        const controller = new AbortController()
        setDetail({loading: true})

        getReceipt(storeId, selected.id, { signal: controller.signal }).then(result => {
            if (active && requestId === receiptDetailRequestRef.current
                && selectedReceiptIdRef.current === String(selected.id)) setDetail({result})
        }).catch(error => {
            if (!active || requestId !== receiptDetailRequestRef.current
                || selectedReceiptIdRef.current !== String(selected.id)) return
            setDetail({error})
            void reportReadError(error)
        })

        return () => {
            active = false
            controller.abort()
            receiptRefreshControllerRef.current?.abort()
            receiptDetailRequestRef.current += 1
        }
    }, [storeId, selected, reportReadError])

    async function refreshAfterMutation(receiptId, result, message) {
        setCreatedStocks(result.stocks ?? [])
        setStockMessage(message)
        setStockRefreshToken(value => value + 1)
        if (selectedReceiptIdRef.current === String(receiptId)) {
            receiptDetailRequestRef.current += 1
            setMutationStocks(result.stocks ?? [])
        }
        setQuery(current => ({...current}))
        if (selectedReceiptIdRef.current === String(receiptId)) {
            setSelected(current => String(current?.id ?? '') === String(receiptId)
                ? {...current, reload: (current.reload ?? 0) + 1} : current)
        }
    }

    async function refreshReceiptDetail(receiptId) {
        const targetId = String(receiptId)
        const requestId = ++receiptDetailRequestRef.current
        receiptRefreshControllerRef.current?.abort()
        const controller = new AbortController()
        receiptRefreshControllerRef.current = controller
        let current
        let stocks
        try {
            current = await getReceipt(storeId, targetId, {signal: controller.signal})
            stocks = await Promise.all(current.items.map(line =>
                getItemStock(storeId, line.itemId, {signal: controller.signal})
            ))
        } catch (error) {
            if (controller.signal.aborted) return
            throw error
        } finally {
            if (receiptRefreshControllerRef.current === controller) receiptRefreshControllerRef.current = undefined
        }
        if (selectedReceiptIdRef.current !== targetId || receiptDetailRequestRef.current !== requestId) return
        setDetail({result: current})
        setMutationStocks(stocks)
        setStockRefreshToken(value => value + 1)
        setQuery(value => ({...value}))
    }

    async function correctLine(receiptId, lineId, body) {
        const result = await correctReceiptLine(storeId, receiptId, lineId, body)
        await refreshAfterMutation(receiptId, result, '입고 수량 정정 후 현재고를 갱신했습니다.')
        return {quantity: body.quantity}
    }

    async function cancelWholeReceipt(receiptId, body) {
        const result = await cancelReceipt(storeId, receiptId, body)
        setRecentRevisionReason({receiptId: String(receiptId), action: '입고 전체 취소', reason: body.reason})
        await refreshAfterMutation(receiptId, result, '입고 취소 후 현재고를 갱신했습니다.')
    }

    function search(filters) {
        selectedReceiptIdRef.current = ''
        setSelected(undefined)
        setQuery({page: 0, filters})
    }

    function changePage(page) {
        selectedReceiptIdRef.current = ''
        setSelected(undefined)
        setQuery(current => ({...current, page}))
    }

    /** 새 입고에는 새 키를 발급하고, 응답이 없으면 원본 입력과 키를 보존한다. */
    async function saveReceipt(body) {
        if (saving.current || unknownSave) return

        const attempt = {key: crypto.randomUUID(), body}
        // 요청 전에 보관해 같은 탭을 새로고침해도 다른 키로 다시 보내지 않게 한다.
        sessionStorage.setItem(attemptStorageKey, JSON.stringify(attempt))
        setCreatedStocks(undefined)
        saving.current = true

        try {
            await submitAttempt(attempt)
        } catch (error) {
            const status = error?.status

            // 명시적인 요청 거절이면 수정 후 새 입고를 시도할 수 있다.
            if (status >= 400 && status < 500 && status !== 408) {
                sessionStorage.removeItem(attemptStorageKey)
            } else {
                setUnknownSave(attempt)
            }
            if (error?.code === 'ACCESS_DENIED' || error?.code === 'ENTITLEMENT_REQUIRED') {
                void reportReadError(error)
            }
            throw error
        } finally {
            saving.current = false
        }
    }

    /** 같은 키와 본문만 재전송해 이번 제출의 서버 결과를 확인한다. */
    async function checkUnknownSave() {
        if (!showCreateForm || !unknownSave || saving.current) return

        const attempt = unknownSave
        saving.current = true
        setUnknownSave({...attempt, checking: true, error: undefined})
        try {
            await submitAttempt(attempt)
            setUnknownSave(undefined)
            setCreateFormKey(current => current + 1)
        } catch (error) {
            if (error?.status === 400 && error.code === 'VALIDATION_FAILED') {
                // 저장 거절이 확정됐으므로 이전 키를 지우고 현재 폼의 입력은 유지한다.
                sessionStorage.removeItem(attemptStorageKey)
                setRetryError(error)
                setUnknownSave(undefined)
                return
            }
            setUnknownSave({...attempt, checking: false, error})
            if (error?.code === 'ACCESS_DENIED' || error?.code === 'ENTITLEMENT_REQUIRED') {
                void reportReadError(error)
            }
        } finally {
            saving.current = false
        }
    }

    /** 서버가 이 요청 키의 입고를 확정한 후에만 입력을 해제하고 화면을 갱신한다. */
    async function submitAttempt({key, body}) {
        const created = await createReceipt(storeId, body, key)
        if (created?.id == null || !Array.isArray(created.stocks)) {
            throw new Error('입고 저장 응답을 확인할 수 없습니다.')
        }

        sessionStorage.removeItem(attemptStorageKey)
        setCreatedStocks(created.stocks)
        setStockRefreshToken(value => value + 1)
        setStockMessage('실입고를 저장했습니다.')
        selectedReceiptIdRef.current = String(created.id)
        setMutationStocks([])
        setSelected({id: created.id})
        setQuery(current => ({...current, page: 0}))
    }

    if (account?.role === 'OWNER' && accessCodes.includes(listing.error?.code)) {
        return <AccessErrorPage account={account} error={listing.error}/>
    }

    const items = catalog.items ?? []
    const itemById = new Map(items.map(item => [String(item.id), item]))

    return (
        <section className="space-y-5">
            <h1 className="page-title">실입고</h1>

            {catalog.loading && <StatusMessage>활성 품목을 불러오는 중입니다.</StatusMessage>}
            {catalog.error && (
                <div className="space-y-2">
                    <FormError error={catalog.error}/>
                    <Button secondary onClick={() => setCatalogRetry(current => current + 1)}>품목 다시 조회</Button>
                </div>
            )}
            {unknownSave && (
                <section className="panel space-y-3" aria-label="실입고 저장 결과 확인">
                    <StatusMessage error>
                        저장 결과를 확인할 수 없습니다. 같은 요청으로 저장 결과를 다시 확인해 주세요.
                    </StatusMessage>
                    <Button secondary disabled={!showCreateForm || unknownSave.checking} onClick={checkUnknownSave}>
                        {unknownSave.checking ? '저장 결과 확인 중…' : '같은 요청 다시 확인'}
                    </Button>
                    <FormError error={unknownSave.error}/>

                </section>
            )}

            {showCreateForm && (
                <ReceiptCreateForm key={createFormKey} storeId={storeId} items={items}
                                   onSave={saveReceipt} onReadError={reportReadError} stockRefreshToken={stockRefreshToken}
                                   retryError={retryError} onClearRetryError={() => setRetryError(undefined)}
                                   outcomeUnknown={Boolean(unknownSave)} initialBody={unknownSave?.body}/>
            )}
            {!canCreate && account?.role === 'OWNER' && (
                <StatusMessage>입고를 등록하려면 유효한 이용권이 필요합니다. 기존 이력은 조회할 수 있습니다.</StatusMessage>
            )}

            {createdStocks && (
                <section className="panel space-y-2" aria-label="현재고">
                    {stockMessage && <StatusMessage>{stockMessage}</StatusMessage>}
                    <h2 className="text-lg font-bold">현재고</h2>
                    <p className="text-sm">최근 처리 후 서버에서 확인한 수량입니다.</p>
                    <ul className="space-y-1">
                        {createdStocks.map(stock => (
                            <li key={stock.itemId} className="flex items-center justify-between gap-3 rounded-lg bg-[#f5f8f4] px-3 py-2">
                                <span>{itemById.get(String(stock.itemId))?.name ?? `품목 #${stock.itemId}`}</span>
                                <strong>{String(stock.quantity)} {stock.unit}</strong>
                            </li>
                        ))}
                    </ul>
                </section>
            )}

            <ReceiptHistory items={items} page={query.page} listing={listing} detail={detail}
                            selectedId={selected?.id} onSearch={search} onPageChange={changePage}
                            onSelect={id => {
                                selectedReceiptIdRef.current = String(id)
                                setMutationStocks([])
                                setSelected({id, reload: 0})
                            }}
                            onRetry={() => setQuery(current => ({...current}))} canCorrect={canCorrect}
                            canCancel={canCancel} stocks={mutationStocks} onCorrectLine={correctLine}
                             onCancelReceipt={cancelWholeReceipt} onRefreshDetail={refreshReceiptDetail}
                             recentRevisionReason={recentRevisionReason}/>
        </section>
    )
}

/** 같은 탭에서 화면에 다시 들어올 때 결과가 확정되지 않은 입고를 복원한다. */
function readPendingAttempt(storageKey) {
    try {
        const attempt = JSON.parse(sessionStorage.getItem(storageKey))
        return typeof attempt?.key === 'string' && typeof attempt.body?.receivedAt === 'string'
            && Array.isArray(attempt.body.items) && attempt.body.items.length > 0 ? attempt : undefined
    } catch {
        return undefined
    }
}
