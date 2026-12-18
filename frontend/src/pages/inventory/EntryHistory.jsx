import { useId, useState } from 'react'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { MAX_PAGE, isMaxPage } from '../../utils/pagination.js'
import { ItemGlyph } from '../items/ItemGlyph.jsx'
import { formatAmount } from '../items/itemDisplay.js'
import { validateReceiptFilters } from '../receipts/receiptForm.js'

const time = new Intl.DateTimeFormat('ko-KR', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Seoul',
})

/** 이력 목록과 상세에서 동일하게 한국 시각을 표시한다. */
export function EntryTime({ value }) {
    return <time dateTime={value}>{time.format(new Date(value))}</time>
}

/** 조회 조건을 접어도 입력 초안과 적용 상태는 유지한다. 실입고는 삭제된 품목 ID도 받는다. */
function HistoryFilters({ items, receiptIds, onSearch, error, itemLabel }) {
    const id = useId()
    const [draft, setDraft] = useState({ fromDate: '', toDate: '', itemId: '' })
    const [invalid, setInvalid] = useState()
    const [filtered, setFiltered] = useState(false)
    const fields = (invalid ?? error)?.fields
    function change(event) {
        const { name, value } = event.target
        setDraft(current => ({ ...current, [name]: value }))
        setInvalid(undefined)
    }
    function search(event) {
        event.preventDefault()
        try {
            const filters = validateReceiptFilters(draft)
            setInvalid(undefined)
            setFiltered(Object.keys(filters).length > 0)
            onSearch(filters)
        } catch (failure) {
            setInvalid(failure)
        }
    }
    return <details className="entry-filters">
        <summary><Icon name="search" size={15} />{filtered ? '조건 적용 중' : '조회 조건'}<Icon name="down" size={14} /></summary>
        <form onSubmit={search}>
            <TextField label="기간 시작" name="fromDate" type="date" value={draft.fromDate}
                error={fields?.fromDate} onChange={change} />
            <TextField label="기간 끝" name="toDate" type="date" value={draft.toDate}
                error={fields?.toDate} onChange={change} />
            {receiptIds ? <div>
                <TextField label="조회 품목 ID" name="itemId" type="text" inputMode="numeric" pattern="[0-9]+"
                    placeholder="전체 품목" list={id} value={draft.itemId} error={fields?.itemId} onChange={change} />
                <datalist id={id}>
                    {[...receiptIds].map(([value, name]) => <option key={value} value={value} label={name} />)}
                </datalist>
            </div> : <label className="grid gap-1 font-semibold">{itemLabel}
                <select name="itemId" value={draft.itemId} onChange={change} className="field"
                    aria-invalid={Boolean(fields?.itemId)} aria-describedby={fields?.itemId ? id : undefined}>
                    <option value="">전체 품목</option>
                    {items.map(item => <option key={item.id} value={String(item.id)}>{item.name}</option>)}
                </select>
                {fields?.itemId && <span id={id} className="font-normal text-danger">{fields.itemId}</span>}
            </label>}
            <Button type="submit">조회</Button>
            {invalid && <div className="col-span-full"><FormError error={invalid} /></div>}
        </form>
    </details>
}

/** 입력 폼과 별도로 조회·재시도·페이지 이동을 처리하며 64비트 건수를 정확히 비교한다. */
export function EntryHistory({ title, listing, page, items, receiptIds, onSearch, onRetry, onPage, empty,
    columns, children, subtitle, itemLabel = '품목', retryLabel = '이력 다시 조회' }) {
    const id = useId()
    const { result, error } = listing
    const pending = listing.pending || listing.loading
    return <section className="entry-card entry-history" aria-labelledby={id}>
        <div className="entry-heading">
            <h2 id={id}>{title} 이력</h2>
            {result && <span className="entry-count">총 {formatAmount(result.totalElements, '건')}</span>}
            {onSearch && <HistoryFilters itemLabel={itemLabel} items={items} receiptIds={receiptIds} onSearch={onSearch} error={error} />}
        </div>
        {subtitle && <p className="entry-subtitle">{subtitle}</p>}
        {pending && <div className="entry-fields"><StatusMessage kind="loading">{title} 이력을 불러오는 중입니다.</StatusMessage></div>}
        {error && <div className="entry-fields">
            <FormError error={error} />
            <Button secondary onClick={onRetry}>{retryLabel}</Button>
        </div>}
        {result?.items.length === 0 && <div className="entry-fields"><StatusMessage kind="empty">{empty}</StatusMessage></div>}
        {result?.items.length > 0 && <table className="entry-table" aria-label={title + ' 이력'}>
            <thead><tr>{['품목명', ...columns, '상세'].map(label => <th key={label} scope="col">{label}</th>)}</tr></thead>
            <tbody>{children}</tbody>
        </table>}
        {result && <EntryPager label={title + ' 이력 페이지'} page={page} result={result} pending={pending} onPage={onPage} />}
    </section>
}

/** 전체 건수는 그대로 유지하고 페이지 이동과 전체 페이지 표시에 같은 서버 상한을 적용한다. */
export function EntryPager({ label, page, result, pending, onPage, always = false, showPageCount = false }) {
    const size = result.size ?? 20
    const total = BigInt(result.totalElements)
    const next = !isMaxPage(page) && BigInt(page + 1) * BigInt(size) < total
    if (!always && !showPageCount && !page && !next) return null
    const pages = Math.min(MAX_PAGE + 1, Math.ceil(Number(total) / size))
    return <nav className="entry-pager" aria-label={label}>
        <Button secondary disabled={page === 0 || pending} onClick={() => onPage(page - 1)}>이전</Button>
        {showPageCount ? <span>{pages ? page + 1 : 0} / {pages} 페이지</span>
            : <span>{page + 1} 페이지 · 총 {formatAmount(total, '건')}</span>}
        <Button secondary disabled={!next || pending} onClick={() => onPage(page + 1)}>다음</Button>
    </nav>
}

/** 품목명과 시각을 한 열에 배치하며 삭제 품목은 식별자로 구분한다. */
export function EntryRow({ item, itemId, date, extra = 0, selected, onSelect, children }) {
    const name = item?.name ?? '품목 #' + itemId
    return <tr>
        <th scope="row">
            <span className="flex items-center gap-1.5"><ItemGlyph name={name} />
                <span>{name}{extra > 0 && ' 외 ' + extra + '건'}</span>
            </span>
            <EntryTime value={date} />
        </th>
        {children}
        <td><button type="button" className="entry-open" aria-haspopup="dialog" aria-pressed={selected}
            aria-label={name + ' 상세 보기'} onClick={onSelect}><Icon name="right" size={16} /></button></td>
    </tr>
}
