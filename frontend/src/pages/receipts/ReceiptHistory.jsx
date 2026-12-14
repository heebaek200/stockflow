import {useEffect, useId, useState} from 'react'
import {FormError} from '../../components/forms/FormError.jsx'
import {TextField} from '../../components/forms/TextField.jsx'
import {Button} from '../../components/ui/Button.jsx'
import {StatusMessage} from '../../components/ui/StatusMessage.jsx'
import {AdjustmentForm} from '../inventory/AdjustmentForm.jsx'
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
                                   canCorrect = false, canCancel = false, stocks = [], onCorrectLine, onCancelReceipt, onRefreshDetail,
                                   recentRevisionReason,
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
            {detail.result && <ReceiptDetail receipt={detail.result} itemById={itemById} canCorrect={canCorrect}
                canCancel={canCancel} stocks={stocks} onCorrectLine={onCorrectLine} onCancelReceipt={onCancelReceipt}
                onRefreshDetail={onRefreshDetail} recentRevisionReason={recentRevisionReason}/>}
        </section>
    )
}

/** 선택한 입고의 상세 응답을 표시한다. 후속 정정·취소 화면은 이 상세를 기준으로 연결한다. */
function ReceiptDetail({receipt, itemById, canCorrect, canCancel, stocks, onCorrectLine, onCancelReceipt, onRefreshDetail, recentRevisionReason}) {
    return (
        <section className="space-y-3 border-t border-[#dce4dc] pt-4">
            <h3 className="text-lg font-semibold">실입고 상세</h3>
            <p><ReceiptTime receipt={receipt}/></p>
            {receipt.cancelled && <StatusMessage>취소된 입고입니다.</StatusMessage>}
            <ReceiptLines lines={receipt.items} itemById={itemById}/>
            {receipt.cancelled && recentRevisionReason?.receiptId === String(receipt.id) && <aside className="rounded-xl border border-[#cfe0d2] bg-[#f3f8f3] p-4" aria-label="입고 취소 사유">
                <div className="flex items-center gap-2">
                    <span aria-hidden="true" className="grid h-8 w-8 place-items-center rounded-full bg-[#dcebdd] text-[#24543a]">✓</span>
                    <div>
                        <h4 className="font-semibold text-[#214a34]">입고 전체 취소 사유</h4>
                        <p className="text-xs text-[#5d6f62]">이번 화면에서 취소가 완료된 사유입니다.</p>
                    </div>
                </div>
                <p className="mt-3 whitespace-pre-wrap break-words rounded-lg bg-white/80 px-3 py-2 text-sm text-[#26392d]">{recentRevisionReason.reason}</p>
            </aside>}
            {!receipt.cancelled && canCorrect && <div className="space-y-3">
                {receipt.items.map(line => <details key={`${line.lineId}:${line.effectiveQuantity}`}
                    className="group rounded-xl border border-[#dce4dc] bg-white">
                    <summary className="flex cursor-pointer list-none items-center justify-between gap-3 rounded-xl px-4 py-3 font-semibold text-[#214a34] hover:bg-[#f5f8f4] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#326047]">
                        <span>수량 정정 · {itemById.get(String(line.itemId))?.name ?? `품목 #${line.itemId}`}</span>
                        <span aria-hidden="true" className="grid h-8 w-8 shrink-0 place-items-center rounded-full bg-[#e8f0e8] text-lg leading-none group-open:rotate-45">+</span>
                    </summary>
                    <div className="border-t border-[#e5ece5] p-3 sm:p-4">
                        <AdjustmentForm key={`${line.lineId}:${line.effectiveQuantity}:form`}
                            title="정정 내용 입력" submitLabel="수량 정정 저장"
                            initialQuantity={line.effectiveQuantity}
                            onSubmit={body => onCorrectLine(receipt.id, line.lineId, body)}
                            onRefresh={() => onRefreshDetail(receipt.id)}/>
                    </div>
                </details>)}
            </div>}
            {!receipt.cancelled && canCancel && <details className="group rounded-xl border border-[#e6d6d3] bg-white">
                <summary className="flex cursor-pointer list-none items-center justify-between gap-3 rounded-xl px-4 py-3 font-semibold text-[#7a3029] hover:bg-[#fcf6f5] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#8b4038]">
                    <span>입고 전체 취소</span>
                    <span aria-hidden="true" className="grid h-8 w-8 shrink-0 place-items-center rounded-full bg-[#f6e9e7] text-lg leading-none group-open:rotate-45">+</span>
                </summary>
                <div className="border-t border-[#f0e3e1] p-3 sm:p-4">
                    <p className="mb-3 text-sm text-[#70453f]">이 입고의 유효 수량 전체를 취소합니다. 사유를 입력해 주세요.</p>
                    <AdjustmentForm title="취소 사유 입력" submitLabel="입고 취소" onSubmit={body => onCancelReceipt(receipt.id, body)}
                        onRefresh={() => onRefreshDetail(receipt.id)}/>
                </div>
            </details>}
            {stocks.length > 0 && <section aria-label="정정·취소 후 현재고" className="rounded-lg bg-[#f5f7f3] p-3">
                <h4 className="font-semibold">현재고</h4>
                <ul>{stocks.map(stock => <li key={stock.itemId}>{itemById.get(String(stock.itemId))?.name ?? `품목 #${stock.itemId}`}
                    {' · '}{String(stock.quantity)} {stock.unit}</li>)}</ul>
            </section>}
        </section>
    )
}

/** 원본 수량과 유효 수량을 각각 표시한다. 취소 후 유효 수량 0도 그대로 보여 준다. */
function ReceiptLines({lines, itemById}) {
    return (
        <ul className="grid gap-2 sm:grid-cols-2">
            {lines.map(line => {
                const item = itemById.get(String(line.itemId))
                const unit = item ? ` ${item.baseUnit}` : ''

                // 삭제된 품목이 활성 목록에 없어도 이력 행과 수량은 보존한다.
                return (
                    <li key={line.lineId} className="rounded-xl border border-[#e5ece5] bg-[#f8faf7] p-3">
                        <span className="font-semibold text-[#26392d]">{item?.name ?? `품목 #${line.itemId}`}</span>
                        <dl className="mt-2 grid grid-cols-2 gap-2 text-sm">
                            <div className="rounded-lg bg-white px-3 py-2">
                                <dt className="text-xs text-[#68786c]">최초 수량</dt>
                                <dd className="mt-0.5 font-semibold">{String(line.quantity)}{unit}</dd>
                            </div>
                            <div className="rounded-lg bg-white px-3 py-2">
                                <dt className="text-xs text-[#68786c]">유효 수량</dt>
                                <dd className="mt-0.5 font-semibold text-[#214a34]">{String(line.effectiveQuantity)}{unit}</dd>
                            </div>
                        </dl>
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
