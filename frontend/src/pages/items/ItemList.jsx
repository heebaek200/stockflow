import { useMemo } from 'react'
import { Button } from '../../components/ui/Button.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { Pager } from '../board/BoardControls.jsx'
import { pageInfo } from '../../utils/pagination.js'
import { useListQuery } from '../../hooks/usePagedList.js'
import { ItemGlyph } from './ItemGlyph.jsx'
import { formatAmount, kindLabels, stockLabels, inventorySummary } from './itemDisplay.js'

const pageSize = 10
const metrics = [
    ['all', '전체 품목', 'box', '전체 보기'],
    ['normal', '정상 재고', 'check', '기준 범위 내'],
    ['low', '부족 재고', 'alert', '입고 필요'],
    ['high', '과잉 재고', 'trend', '수량 확인'],
]
const emptyFilters = { term: '', kind: '', state: '' }

/** 정상·부족·과잉을 문구로 구분한다. 미조회 수량에는 상태를 부여하지 않는다. */
export function StockBadge({ state }) {
    if (!state) return <span className="text-muted">—</span>
    return <span className="stock-badge" data-stock={state}>{stockLabels[state]}</span>
}

/** 네 지표는 검색 조건과 관계없이 점포 전체를 나타내며 클릭하면 해당 상태의 목록을 연다. */
function StockMetrics({ counts, filters, onFilter }) {
    return <div className="grid grid-cols-2 gap-2.5 sm:gap-4 md:grid-cols-4" role="group" aria-label="재고 현황">
        {metrics.map(([state, title, icon, hint]) => {
            const value = state === 'all' ? '' : state
            const ready = counts && (state === 'all' || !counts.pending)
            return <button key={state} type="button" data-stock={state} className="stock-metric"
                aria-pressed={filters.state === value && !filters.kind && !filters.term}
                onClick={() => onFilter({ ...emptyFilters, state: value })}>
                <span className="flex items-center gap-2 font-bold"><span className="item-glyph"><Icon name={icon} /></span>{title}</span>
                <strong>{ready ? <>{formatAmount(counts[state], '')}<small>개</small></> : '—'}</strong>
                <span className="flex items-center gap-1 text-xs font-medium">{hint}<Icon name="right" size={12} /></span>
            </button>
        })}
    </div>
}

/** 입력 즉시 모든 활성 품목을 검색하고 조건 변경 시 첫 페이지로 이동한다. */
function Filters({ filters, onFilter }) {
    function change(event) {
        onFilter({ ...filters, [event.target.name]: event.target.value })
    }
    return <div className="item-filters" role="search" aria-label="품목 검색">
        <label className="relative col-span-2 min-w-0 sm:col-auto">
            <span className="absolute top-1/2 left-3 -translate-y-1/2 text-muted"><Icon name="search" size={16} /></span>
            <input type="search" name="term" aria-label="품목명 검색" placeholder="품목명 검색"
                className="field pl-9" value={filters.term} onChange={change} />
        </label>
        <select name="kind" aria-label="품목 유형" className="field" value={filters.kind} onChange={change}>
            <option value="">유형 전체</option>
            {Object.entries(kindLabels).map(([id, label]) => <option key={id} value={id}>{label}</option>)}
        </select>
        <select name="state" aria-label="재고 상태" className="field" value={filters.state} onChange={change}>
            <option value="">상태 전체</option>
            {Object.entries(stockLabels).map(([id, label]) => <option key={id} value={id}>{label}</option>)}
        </select>
    </div>
}

/** 작은 화면은 품목명·현재고·상태를 우선하고 나머지 값은 상세에서 확인한다. */
function ItemTable({ rows, owner, onSelect, stockTraceIds }) {
    return <table className="item-table" aria-label="품목 목록">
        <thead><tr>
            <th scope="col">품목명</th>
            <th scope="col" className="item-extra">유형</th>
            <th scope="col" className="item-extra">기본 단가</th>
            <th scope="col">현재고</th>
            {owner && <>
                <th scope="col" className="item-limit">부족 기준</th>
                <th scope="col" className="item-limit">과잉 기준</th>
            </>}
            <th scope="col">재고 상태</th>
        </tr></thead>
        <tbody>{rows.map(({ item, stock, state }) => <tr key={item.id}>
            <th scope="row">
                <button type="button" onClick={() => onSelect(String(item.id))} aria-haspopup="dialog">
                    <ItemGlyph name={item.name} /><span>{item.name}</span>
                </button>
            </th>
            <td className="item-extra">{kindLabels[item.itemKind]}</td>
            <td className="item-extra">{formatAmount(item.defaultSaleUnitPrice, '원')}</td>
            <td className="font-bold" data-field="quantity">
                {stock ? formatAmount(stock.quantity, stock.unit) : stock === null
                    ? <StatusMessage error traceId={stockTraceIds?.get(String(item.id))}>조회 실패</StatusMessage> : '조회 중'}
            </td>
            {owner && <>
                <td className="item-limit">{formatAmount(item.shortageThreshold, item.baseUnit)}</td>
                <td className="item-limit">{formatAmount(item.overstockThreshold, item.baseUnit)}</td>
            </>}
            <td><StockBadge state={state} /></td>
        </tr>)}</tbody>
    </table>
}

/** 현재고 갱신이나 삭제로 마지막 페이지가 사라져도 선택 가능한 목록을 유지한다. */
export function ItemList({ catalog, owner, onSelect, initialState = '' }) {
    const { items, stocks, stockTraceIds, error, reload } = catalog
    const { filters, setFilters, page, setPage } = useListQuery({ ...emptyFilters, state: initialState })
    const { rows, counts } = useMemo(() => inventorySummary(items, stocks), [items, stocks])
    const term = filters.term.trim().toLowerCase()
    const matches = rows.filter(({ item, state }) => (!term || item.name.toLowerCase().includes(term))
        && (!filters.kind || filters.kind === item.itemKind) && (!filters.state || filters.state === state))
    const data = { totalElements: matches.length, size: pageSize }
    const current = Math.min(page, pageInfo(data).lastPage)
    const start = current * pageSize

    return <>
        <StockMetrics counts={counts} filters={filters} onFilter={setFilters} />
        <section className="rounded-panel border border-line bg-surface shadow-xs" aria-labelledby="items-title">
            <div className="flex flex-wrap items-center justify-between gap-3 p-3 sm:px-5 sm:py-4">
                <h2 id="items-title" className="font-bold sm:text-lg">품목 목록</h2>
                <Filters filters={filters} onFilter={setFilters} />
            </div>
            {error && <div className="space-y-3 p-4"><FormError error={error} />
                <Button secondary onClick={reload}>다시 조회</Button></div>}
            {!items && !error && <StatusMessage kind="loading">품목 목록을 불러오는 중입니다.</StatusMessage>}
            {counts?.failed > 0 && <div className="flex flex-wrap items-center gap-2 px-3 pb-3">
                <StatusMessage warning>현재고 조회에 실패한 {counts.failed}개 품목은 상태별 집계에서 제외했습니다.</StatusMessage>
                <Button secondary onClick={reload}>다시 조회</Button>
            </div>}
            {items && !matches.length && <div className="p-4">
                {counts.pending > 0 && filters.state ? <StatusMessage kind="loading">재고 상태를 확인하는 중입니다.</StatusMessage>
                    : <StatusMessage kind="empty">{items.length ? '검색 조건에 맞는 품목이 없습니다.' : '표시할 활성 품목이 없습니다.'}</StatusMessage>}
            </div>}
            {matches.length > 0 && <ItemTable rows={matches.slice(start, start + pageSize)} owner={owner} onSelect={onSelect} stockTraceIds={stockTraceIds} />}
            {items && <div className="item-pages">
                <span role="status">총 {formatAmount(matches.length, '개')}</span>
                {matches.length > pageSize && <Pager data={{ ...data, page: current }} move={setPage} />}
            </div>}
        </section>
    </>
}
