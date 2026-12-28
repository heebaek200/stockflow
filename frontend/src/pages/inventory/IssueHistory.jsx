import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'
import { useEffect, useMemo, useState, useSyncExternalStore } from 'react'
import { listItemMovements } from '../../api/inventoryApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { formatAmount } from '../items/itemDisplay.js'
import { EntryHistory, EntryRow, EntryTime } from './EntryHistory.jsx'
import { useListQuery } from '../../hooks/usePagedList.js'

const types = catalog({ CONSUMPTION_ISSUE: fixed("issuehistory.consumption"), OTHER_ISSUE: fixed("issuehistory.wasteOrLoss") })
const size = 20

/** 점포 단위 출고 목록이 없으므로 선택 품목의 실제 출고 변동만 최신 버전부터 표시한다. */
export function IssueHistory({ storeId, item, reload }) {
    const [retry, setRetry] = useState(0)
    const { page, setPage } = useListQuery()
    const [detail, setDetail] = useState()
    const request = useMemo(() => createLatestRequest(
        signal => listItemMovements(storeId, item.id, 0, { signal }),
        {
            mapData: result => result.items.filter(row => types[row.type]).reverse(),
            isEmpty: rows => rows.length === 0,
            initialStatus: item ? 'loading' : 'idle',
        },
    ), [storeId, item, reload, retry])
    const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)

    useEffect(() => {
        if (!item) return
        setPage(0)
        void request.load()
        return request.cancel
    }, [request, item, setPage])

    const items = state.data
    const rows = items?.slice(page * size, (page + 1) * size) ?? []
    const listing = !item || items
        ? { result: { items: rows, size, totalElements: items?.length ?? 0 } }
        : { pending: state.pending, error: state.error }
    return <>
        <EntryHistory title={t("layoutnavigation.stockIssues")} subtitle={item && t("issuehistory.selectedItem") + " " + item.name} columns={[t("issuehistory.quantity"), t("issuehistory.type")]}
            listing={listing} page={page} onPage={setPage} onRetry={() => setRetry(value => value + 1)}
            empty={item ? t("issuehistory.noStockIssueHistoryForThisItem") : t("issuehistory.selectAnItemToViewItsStockIssueHistory")}>
            {rows.map(row => <EntryRow key={row.id} item={item} date={row.occurredAt}
                selected={row === detail} onSelect={() => setDetail(row)}>
                <td>{formatAmount(-BigInt(row.quantityDelta), item.baseUnit)}</td>
                <td>{types[row.type]}</td>
            </EntryRow>)}
        </EntryHistory>
        {detail && <DetailDialog title={t("issuehistory.stockIssueDetails")} onClose={() => setDetail(undefined)}>
            <div className="entry-detail">
                <strong><TranslatedItemName item={item} /></strong>
                <EntryTime value={detail.occurredAt} />
                <dl className="entry-facts">
                    <div><dt>{t("issuehistory.issueQuantity")}</dt><dd>{formatAmount(-BigInt(detail.quantityDelta), item.baseUnit)}</dd></div>
                    <div><dt>{t("issuehistory.issueType")}</dt><dd>{types[detail.type]}</dd></div>
                </dl>
            </div>
        </DetailDialog>}
    </>
}
