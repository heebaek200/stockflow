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

    async function saveReceipt(body) {
        setCreatedStocks(undefined)

        try {
            const created = await createReceipt(storeId, body)
            setCreatedStocks(created.stocks)
            setSelected({id: created.id})
            // POST가 이미 성공했으므로 후속 조회 오류는 각 조회 영역에서 처리한다.
            setQuery(current => ({...current, page: 0}))
        } catch (error) {
            if (error?.code === 'ACCESS_DENIED' || error?.code === 'ENTITLEMENT_REQUIRED') {
                void reportReadError(error)
            }
            throw error
        }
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

            {canCreate && catalog.items && (
                <ReceiptCreateForm storeId={storeId} items={items} onSave={saveReceipt}
                                   onReadError={reportReadError}/>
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