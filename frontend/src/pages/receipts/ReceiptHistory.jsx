import {useEffect, useId, useState} from 'react'
import {FormError} from '../../components/forms/FormError.jsx'
import {TextField} from '../../components/forms/TextField.jsx'
import {Button} from '../../components/ui/Button.jsx'
import {StatusMessage} from '../../components/ui/StatusMessage.jsx'
import {validateReceiptFilters} from './receiptForm.js'

const maxPage = 21_474_836
const receiptTime = new Intl.DateTimeFormat('ko-KR', {
    dateStyle: 'medium',
    timeStyle: 'short',
    timeZone: 'Asia/Seoul',
})

/** 실입고 조건을 입력받고, 조회된 목록과 선택한 입고의 상세를 보여 준다. */
export function ReceiptHistory({
                                   items, page, listing, detail, selectedId, onSearch, onPageChange, onSelect, onRetry,
                               }) {
    const [draft, setDraft] = useState({fromDate: '', toDate: '', itemId: ''})
    const [filterError, setFilterError] = useState()
    const itemById = new Map(items.map(item => [String(item.id), item]))
    const result = listing.result
    const filterListId = useId()
    const [seenItemIds, setSeenItemIds] = useState(() => new Set())

    useEffect(() => {
        // 현재 페이지와 상세에서 발견한 품목 ID를 이력 조회 후보로 보존한다.
        const ids = [
            ...(result?.items ?? []).flatMap(receipt => receipt.items.map(line => String(line.itemId))),
            ...(detail.result?.items ?? []).map(line => String(line.itemId)),
        ]

        if (ids.length === 0) return
        setSeenItemIds(current => ids.every(id => current.has(id)) ? current : new Set([...current, ...ids]))
    }, [result, detail.result])

    const filterItemIds = new Set([...itemById.keys(), ...seenItemIds])

    function change(event) {
        const {name, value} = event.target
        setDraft(current => ({...current, [name]: value}))
        setFilterError(undefined)
    }

    function submit(event) {
        event.preventDefault()

        try {
            const filters = validateReceiptFilters(draft)
            setFilterError(undefined)
            // 적용된 조건과 페이지 0은 부모가 한 번에 변경한다.
            onSearch(filters)
        } catch (error) {
            setFilterError(error)
        }
    }

    // 전체 건수는 64비트일 수 있으므로 Number로 변환하지 않고 비교한다.
    const hasNext = result && page < maxPage
        && (BigInt(page) + 1n) * BigInt(result.size) < BigInt(result.totalElements)
    const fields = (filterError ?? listing.error)?.fields

    return (
        <section className="panel space-y-4">
            <h2 className="text-xl font-bold">실입고 이력</h2>

            <form className="space-y-3" onSubmit={submit}>
                <div className="grid gap-3 sm:grid-cols-3">
                    <TextField label="기간 시작" name="fromDate" type="date"
                               value={draft.fromDate} error={fields?.fromDate} onChange={change}/>
                    <TextField label="기간 끝" name="toDate" type="date"
                               value={draft.toDate} error={fields?.toDate} onChange={change}/>
                    <div className="space-y-1">
                        <TextField label="조회 품목 ID" name="itemId" type="text"
                                   inputMode="numeric" pattern="[0-9]+" list={filterListId}
                                   value={draft.itemId} error={fields?.itemId} onChange={change}/>
                        <datalist id={filterListId}>
                            {[...filterItemIds].map(id => (
                                <option key={id} value={id} label={itemById.get(id)?.name ?? `품목 #${id}`}/>
                            ))}
                        </datalist>
                        <p className="text-sm">비워 두면 전체 품목을 조회합니다.</p>
                    </div>
                </div>
                <Button type="submit">조회</Button>
                <FormError error={filterError}/>
            </form>

            {listing.loading && <StatusMessage>실입고 이력을 불러오는 중입니다.</StatusMessage>}
            {listing.error && (
                <div className="space-y-2">
                    <FormError error={listing.error}/>
                    <Button secondary onClick={onRetry}>이력 다시 조회</Button>
                </div>
            )}
            {!listing.loading && result?.items.length === 0 && (
                <StatusMessage>조건에 맞는 입고 기록이 없습니다.</StatusMessage>
            )}

            {result?.items.length > 0 && (
                <div className="overflow-x-auto">
                    <table className="w-full text-left text-sm">
                        <thead>
                        <tr>
                            <th scope="col" className="px-3 py-2">입고 시각</th>
                            <th scope="col" className="px-3 py-2">품목과 수량</th>
                            <th scope="col" className="px-3 py-2">상세</th>
                        </tr>
                        </thead>
                        <tbody>
                        {result.items.map(receipt => (
                            <tr key={receipt.id} className="border-t border-[#dce4dc] align-top">
                                <td className="px-3 py-2">
                                    <ReceiptTime receipt={receipt}/>
                                    {receipt.cancelled && <p>취소됨</p>}
                                </td>
                                <td className="px-3 py-2">
                                    <ReceiptLines lines={receipt.items} itemById={itemById}/>
                                </td>
                                <td className="px-3 py-2">
                                    <Button secondary aria-pressed={String(receipt.id) === String(selectedId)}
                                            onClick={() => onSelect(receipt.id)}>상세 보기</Button>
                                </td>
                            </tr>
                        ))}
                        </tbody>
                    </table>
                </div>
            )}

            {(page > 0 || hasNext) && (
                <nav aria-label="실입고 이력 페이지" className="flex flex-wrap items-center gap-3">
                    <Button secondary disabled={page === 0 || listing.loading}
                            onClick={() => onPageChange(page - 1)}>이전</Button>
                    <span>{page + 1} 페이지</span>
                    <Button secondary disabled={!hasNext || listing.loading}
                            onClick={() => onPageChange(page + 1)}>다음</Button>
                </nav>
            )}

            {detail.loading && <StatusMessage>실입고 상세를 불러오는 중입니다.</StatusMessage>}
            <FormError error={detail.error}/>
            {detail.result && <ReceiptDetail receipt={detail.result} itemById={itemById}/>}
        </section>
    )
}

/** 선택한 입고의 상세 응답을 표시한다. 후속 정정·취소 화면은 이 상세를 기준으로 연결한다. */
function ReceiptDetail({receipt, itemById}) {
    return (
        <section className="space-y-3 border-t border-[#dce4dc] pt-4">
            <h3 className="text-lg font-semibold">실입고 상세</h3>
            <p><ReceiptTime receipt={receipt}/></p>
            {receipt.cancelled && <StatusMessage>취소된 입고입니다.</StatusMessage>}
            <ReceiptLines lines={receipt.items} itemById={itemById}/>
        </section>
    )
}

/** 원본 수량과 유효 수량을 각각 표시한다. 취소 후 유효 수량 0도 그대로 보여 준다. */
function ReceiptLines({lines, itemById}) {
    return (
        <ul className="space-y-2">
            {lines.map(line => {
                const item = itemById.get(String(line.itemId))
                const unit = item ? ` ${item.baseUnit}` : ''

                // 삭제된 품목이 활성 목록에 없어도 이력 행과 수량은 보존한다.
                return (
                    <li key={line.lineId}>
                        <span className="font-semibold">{item?.name ?? `품목 #${line.itemId}`}</span>
                        <p>최초 {String(line.quantity)}{unit} · 유효 {String(line.effectiveQuantity)}{unit}</p>
                    </li>
                )
            })}
        </ul>
    )
}

/** API가 준 오프셋 시각을 한국 시간으로 표시한다. */
function ReceiptTime({receipt}) {
    return <time dateTime={receipt.receivedAt}>{receiptTime.format(new Date(receipt.receivedAt))}</time>
}