import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'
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
const metrics = catalog([
    ['all', fixed("entryhistory.allItems"), 'box', fixed("ownerboardpage.viewAll")],
    ['normal', fixed("itemlist.normalStock"), 'check', fixed("itemlist.withinThresholdRange")],
    ['low', fixed("itemlist.lowStockItems"), 'alert', fixed("itemlist.receiptNeeded")],
    ['high', fixed("itemlist.excessStockItems"), 'trend', fixed("itemlist.checkQuantity")],
])
const emptyFilters = { term: '', kind: '', state: '' }

/** 정상·부족·과잉을 문구로 구분한다. 미조회 수량에는 상태를 부여하지 않는다. */
export function StockBadge({ state }) {
    if (!state) return <span className="text-muted">—</span>
    return <span className="stock-badge" data-stock={state}>{stockLabels[state]}</span>
}

/** 네 지표는 검색 조건과 관계없이 점포 전체를 나타내며 클릭하면 해당 상태의 목록을 연다. */
function StockMetrics({ counts, filters, onFilter }) {
    return <div className="grid grid-cols-2 gap-2.5 sm:gap-4 md:grid-cols-4" role="group" aria-label={t("itemlist.stockOverview")}>
        {metrics.map(([state, title, icon, hint]) => {
            const value = state === 'all' ? '' : state
            const ready = counts && (state === 'all' || !counts.pending)
            return <button key={state} type="button" data-stock={state} className="stock-metric"
                aria-pressed={filters.state === value && !filters.kind && !filters.term}
                onClick={() => onFilter({ ...emptyFilters, state: value })}>
                <span className="flex items-center gap-2 font-bold"><span className="item-glyph"><Icon name={icon} /></span>{title}</span>
                <strong>{ready ? <>{formatAmount(counts[state], '')}<small>{t("comments.units")}</small></> : '—'}</strong>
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
    return <div className="item-filters" role="search" aria-label={t("itemlist.itemSearch")}>
        <label className="relative col-span-2 min-w-0 sm:col-auto">
            <span className="absolute top-1/2 left-3 -translate-y-1/2 text-muted"><Icon name="search" size={16} /></span>
            <input type="search" name="term" aria-label={t("itemlist.searchItemNames")} placeholder={t("itemlist.searchItemNames")}
                className="field pl-9" value={filters.term} onChange={change} />
        </label>
        <select name="kind" aria-label={t("itemeditorform.itemType")} className="field" value={filters.kind} onChange={change}>
            <option value="">{t("itemlist.allTypes")}</option>
            {Object.entries(kindLabels).map(([id, label]) => <option key={id} value={id}>{label}</option>)}
        </select>
        <select name="state" aria-label={t("itemlist.stockStatus")} className="field" value={filters.state} onChange={change}>
            <option value="">{t("itemlist.allStatuses")}</option>
            {Object.entries(stockLabels).map(([id, label]) => <option key={id} value={id}>{label}</option>)}
        </select>
    </div>
}

/** 작은 화면은 품목명·현재고·상태를 우선하고 나머지 값은 상세에서 확인한다. */
function ItemTable({ rows, owner, onSelect }) {
    return <table className="item-table" aria-label={t("itemlist.itemList")}>
        <thead><tr>
            <th scope="col">{t("entryhistory.itemName")}</th>
            <th scope="col" className="item-extra">{t("itemlist.type")}</th>
            <th scope="col" className="item-extra">{t("itemlist.defaultUnitPrice")}</th>
            <th scope="col">{t("adjustmentform.currentStock")}</th>
            {owner && <>
                <th scope="col" className="item-limit">{t("itemlist.lowThreshold")}</th>
                <th scope="col" className="item-limit">{t("itemlist.excessThreshold")}</th>
            </>}
            <th scope="col">{t("itemlist.stockStatus")}</th>
        </tr></thead>
        <tbody>{rows.map(({ item, stock, state }) => <tr key={item.id}>
            <th scope="row">
                <button type="button" onClick={() => onSelect(String(item.id))} aria-haspopup="dialog">
                    <ItemGlyph name={item.name} /><span><TranslatedItemName item={item} /></span>
                </button>
            </th>
            <td className="item-extra">{kindLabels[item.itemKind]}</td>
            <td className="item-extra">{formatAmount(item.defaultSaleUnitPrice, t("paymentsmoketest.krw"))}</td>
            <td className="font-bold" data-field="quantity">
                {stock ? formatAmount(stock.quantity, stock.unit) : stock === null ? t("entrylayout.loadFailed") : t("entrylayout.loading")}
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
    const { items, stocks, error, reload } = catalog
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
                <h2 id="items-title" className="font-bold sm:text-lg">{t("itemlist.itemList")}</h2>
                <Filters filters={filters} onFilter={setFilters} />
            </div>
            {error && <div className="space-y-3 p-4"><FormError error={error} />
                <Button secondary onClick={reload}>{t("boardcontrols.reload")}</Button></div>}
            {!items && !error && <StatusMessage kind="loading">{t("itemlist.loadingItemList")}</StatusMessage>}
            {counts?.failed > 0 && <div className="flex flex-wrap items-center gap-2 px-3 pb-3">
                <StatusMessage warning>{t("itemlist.stockLookupFailedFor") + " "}{counts.failed}{t("itemlist.itemsWereExcludedFromStatusCounts")}</StatusMessage>
                <Button secondary onClick={reload}>{t("boardcontrols.reload")}</Button>
            </div>}
            {items && !matches.length && <div className="p-4">
                {counts.pending > 0 && filters.state ? <StatusMessage kind="loading">{t("itemlist.checkingStockStatus")}</StatusMessage>
                    : <StatusMessage kind="empty">{items.length ? t("itemlist.noItemsMatchTheSearchCriteria") : t("itemlist.noActiveItemsToDisplay")}</StatusMessage>}
            </div>}
            {matches.length > 0 && <ItemTable rows={matches.slice(start, start + pageSize)} owner={owner} onSelect={onSelect} />}
            {items && <div className="item-pages">
                <span role="status">{t("billingpanels.total") + " "}{formatAmount(matches.length, t("comments.units"))}</span>
                {matches.length > pageSize && <Pager data={{ ...data, page: current }} move={setPage} />}
            </div>}
        </section>
    </>
}
