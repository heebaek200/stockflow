import { useEffect, useMemo, useState, useSyncExternalStore } from 'react'
import { listItemMovements } from '../../api/inventoryApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { formatAmount } from '../items/itemDisplay.js'
import { EntryHistory, EntryRow, EntryTime } from './EntryHistory.jsx'
import { useListQuery } from '../../hooks/usePagedList.js'

const types = { CONSUMPTION_ISSUE: '소비', OTHER_ISSUE: '폐기·분실' }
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
        <EntryHistory title="출고" subtitle={item && '선택 품목 · ' + item.name} columns={['수량', '구분']}
            listing={listing} page={page} onPage={setPage} onRetry={() => setRetry(value => value + 1)}
            empty={item ? '이 품목의 출고 이력이 없습니다.' : '품목을 선택하면 출고 이력이 표시됩니다.'}>
            {rows.map(row => <EntryRow key={row.id} item={item} date={row.occurredAt}
                selected={row === detail} onSelect={() => setDetail(row)}>
                <td>{formatAmount(-BigInt(row.quantityDelta), item.baseUnit)}</td>
                <td>{types[row.type]}</td>
            </EntryRow>)}
        </EntryHistory>
        {detail && <DetailDialog title="출고 상세" onClose={() => setDetail(undefined)}>
            <div className="entry-detail">
                <strong>{item.name}</strong>
                <EntryTime value={detail.occurredAt} />
                <dl className="entry-facts">
                    <div><dt>출고 수량</dt><dd>{formatAmount(-BigInt(detail.quantityDelta), item.baseUnit)}</dd></div>
                    <div><dt>출고 구분</dt><dd>{types[detail.type]}</dd></div>
                </dl>
            </div>
        </DetailDialog>}
    </>
}
