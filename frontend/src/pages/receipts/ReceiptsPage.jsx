import {useCallback, useEffect, useRef, useState} from 'react'
import {listItems} from '../../api/inventoryApi.js'
import {createReceipt, getReceipt, listReceipts} from '../../api/receiptApi.js'
import {FormError} from '../../components/forms/FormError.jsx'
import {Button} from '../../components/ui/Button.jsx'
import {StatusMessage} from '../../components/ui/StatusMessage.jsx'
import {AccessErrorPage} from '../AccessErrorPage.jsx'
import {ReceiptCreateForm} from './ReceiptCreateForm.jsx'
import {ReceiptHistory} from './ReceiptHistory.jsx'

const pageSize = 20
const catalogPageSize = 100
const accessCodes = ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND']

/** 점포의 실입고 등록과 이력 조회를 연결하고, 조회 범위와 등록 권한을 구분한다. */
export function ReceiptsPage({account, storeId, onApiError}) {
    const [query, setQuery] = useState({page: 0, filters: {}})
    const [listing, setListing] = useState({loading: true})
    const [selected, setSelected] = useState()
    const [detail, setDetail] = useState({})
    const [catalog, setCatalog] = useState({loading: true})
    const [catalogRetry, setCatalogRetry] = useState(0)
    const [createdStocks, setCreatedStocks] = useState()
    const [unknownSave, setUnknownSave] = useState()
    const [createFormKey, setCreateFormKey] = useState(0)
    const accessCheck = useRef(null)

    const canCreate = account?.role === 'OWNER'
        ? account.ownerContext?.entitlementState === 'ACTIVE'
        : account?.role === 'STAFF' && account.entitlementActive === true
        && String(account.staffContext?.storeId ?? '') === String(storeId)

    useEffect(() => {
        accessCheck.current = {pending: null, reported: false}
        return () => {
            accessCheck.current = null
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
            check.pending = listReceipts(storeId, {page: 0, size: 1})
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
        setCatalog({loading: true})

        async function loadCatalog() {
            const items = []

            try {
                // 첫 페이지를 넘는 활성 품목도 등록과 필터에서 선택할 수 있게 한다.
                for (let page = 0; active; page += 1) {
                    const result = await listItems(storeId, {page, size: catalogPageSize})
                    if (!active) return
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
        }
    }, [storeId, catalogRetry, reportReadError])

    useEffect(() => {
        let active = true
        setListing({loading: true})

        listReceipts(storeId, {...query.filters, page: query.page, size: pageSize}).then(result => {
            if (active) setListing({result})
        }).catch(error => {
            if (!active) return
            setListing({error})
            void reportReadError(error, true)
        })

        // 필터나 페이지를 바꾼 후 도착한 이전 결과는 표시하지 않는다.
        return () => {
            active = false
        }
    }, [storeId, query, reportReadError])

    useEffect(() => {
        if (!selected) {
            setDetail({})
            return undefined
        }

        let active = true
        setDetail({loading: true})

        getReceipt(storeId, selected.id).then(result => {
            if (active) setDetail({result})
        }).catch(error => {
            if (!active) return
            setDetail({error})
            void reportReadError(error)
        })

        return () => {
            active = false
        }
    }, [storeId, selected, reportReadError])

    function search(filters) {
        setSelected(undefined)
        setQuery({page: 0, filters})
    }

    function changePage(page) {
        setSelected(undefined)
        setQuery(current => ({...current, page}))
    }

    /** 저장 결과가 확정된 경우에만 새 입고의 상세와 현재고를 갱신한다. */
    async function saveReceipt(body) {
        setCreatedStocks(undefined)

        try {
            const created = await createReceipt(storeId, body)
            if (created?.id == null || !Array.isArray(created.stocks)) {
                throw new Error('입고 저장 응답을 확인할 수 없습니다.')
            }

            setCreatedStocks(created.stocks)
            setSelected({id: created.id})
            setQuery(current => ({...current, page: 0}))
        } catch (error) {
            const status = error?.status

            // 서버에 저장됐는지 알 수 없는 경우에는 같은 입력의 재제출을 잠근다.
            if (status == null || status === 0 || status === 408 || status >= 500
                || (status >= 200 && status < 300)) {
                setUnknownSave({body, checking: false, checked: false})
            }
            if (error?.code === 'ACCESS_DENIED' || error?.code === 'ENTITLEMENT_REQUIRED') {
                void reportReadError(error)
            }
            throw error
        }
    }

    /** 새 입고 요청을 보내지 않고 이번 제출과 일치하는 기존 기록을 조회한다. */
    async function checkUnknownSave() {
        if (!unknownSave || unknownSave.checking) return

        const {body} = unknownSave
        setUnknownSave({body, checking: true, checked: false})

        try {
            const match = await findReceiptFromAttempt(storeId, body)
            setUnknownSave({body, checking: false, checked: true, match})
            setQuery(current => ({...current, page: 0}))

            if (match) setSelected({id: match.id})
        } catch (error) {
            setUnknownSave({body, checking: false, checked: false, error})
            void reportReadError(error, true)
        }
    }

    /** 기존 기록을 확인했으면 보존하던 입력을 비우고 다음 입고를 시작할 수 있게 한다. */
    function finishUnknownSave() {
        setUnknownSave(undefined)
        setCreateFormKey(current => current + 1)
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
                        저장 결과를 확인할 수 없습니다. 다시 저장하기 전에 실입고 이력을 확인해 주세요.
                    </StatusMessage>
                    <Button secondary disabled={unknownSave.checking} onClick={checkUnknownSave}>
                        {unknownSave.checking ? '이력 확인 중…' : '저장 결과 확인'}
                    </Button>
                    <FormError error={unknownSave.error}/>

                    {unknownSave.match && (
                        <>
                            <StatusMessage>같은 시각과 수량의 입고를 찾았습니다. 아래 상세를 확인해 주세요.</StatusMessage>
                            <Button secondary onClick={finishUnknownSave}>
                                반영된 기록 확인 · 입력 비우기
                            </Button>
                        </>
                    )}

                    {unknownSave.checked && !unknownSave.match && (
                        <>
                            <StatusMessage>조회한 이력에 일치하는 입고가 없습니다. 미반영을 확인한 경우에만 다시 저장해 주세요.</StatusMessage>
                            <Button secondary onClick={() => setUnknownSave(undefined)}>
                                미반영 확인 · 저장 버튼 다시 열기
                            </Button>
                        </>
                    )}
                </section>
            )}

            {canCreate && catalog.items && (
                <ReceiptCreateForm key={createFormKey} storeId={storeId} items={items}
                                   onSave={saveReceipt} onReadError={reportReadError}
                                   outcomeUnknown={Boolean(unknownSave)}/>
            )}
            {!canCreate && account?.role === 'OWNER' && (
                <StatusMessage>입고를 등록하려면 유효한 이용권이 필요합니다. 기존 이력은 조회할 수 있습니다.</StatusMessage>
            )}

            {createdStocks && (
                <section className="panel space-y-2" aria-label="입고 저장 결과">
                    <StatusMessage>실입고를 저장했습니다.</StatusMessage>
                    <ul>
                        {createdStocks.map(stock => (
                            <li key={stock.itemId}>
                                {itemById.get(String(stock.itemId))?.name ?? '품목 정보 없음'}
                                {' · 현재고 '}{String(stock.quantity)} {stock.unit}
                            </li>
                        ))}
                    </ul>
                </section>
            )}

            <ReceiptHistory items={items} page={query.page} listing={listing} detail={detail}
                            selectedId={selected?.id} onSearch={search} onPageChange={changePage}
                            onSelect={id => setSelected({id})} onRetry={() => setQuery(current => ({...current}))}/>
        </section>
    )
}

/** 같은 업무일의 이력에서 제출한 시각과 최초 품목별 수량이 일치하는 기록을 찾는다. */
async function findReceiptFromAttempt(storeId, body) {
    const businessDate = body.receivedAt.slice(0, 10)
    const submittedAt = Date.parse(body.receivedAt)
    const quantities = new Map(body.items.map(line => [String(line.itemId), String(line.quantity)]))

    for (let page = 0; page <= 21_474_836; page += 1) {
        const result = await listReceipts(storeId, {
            page,
            size: 100,
            fromDate: businessDate,
            toDate: businessDate,
            itemId: body.items[0].itemId,
        })

        // 품목 필터는 해당 품목이 포함된 입고의 모든 상세 줄을 반환한다.
        const match = result.items.find(receipt => Date.parse(receipt.receivedAt) === submittedAt
            && receipt.items.length === quantities.size
            && receipt.items.every(line => quantities.get(String(line.itemId)) === String(line.quantity)))

        if (match) return match
        if (result.items.length === 0
            || BigInt(page + 1) * BigInt(result.size) >= BigInt(result.totalElements)) return null
    }

    throw new Error('조회 가능한 범위를 넘었습니다. 이력에서 저장 결과를 직접 확인해 주세요.')
}