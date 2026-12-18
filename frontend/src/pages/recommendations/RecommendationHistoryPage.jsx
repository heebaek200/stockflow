import { useState } from 'react'
import { listItems } from '../../api/inventoryApi.js'
import { loadChoices } from '../../api/purchaseApi.js'
import { getRecommendation, listRecommendations } from '../../api/recommendationApi.js'
import { formatTurnoverMetric as format } from '../../api/turnoverJson.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { historyFilters, historyQuery } from './recommendationReadState.js'
import { useRecommendationRead } from './useRecommendationRead.js'
import { RecommendationReadStatus } from './RecommendationReadStatus.jsx'
import { RecommendationResult } from './RecommendationResult.jsx'

export function RecommendationHistoryPage(props) {
  if (props.account?.role !== 'OWNER') return <AccessErrorPage error={{ code: 'ACCESS_DENIED' }} account={props.account} />
  return <History key={`${props.account.accountId}:${props.storeId}`} {...props} />
}

function History({ storeId, account }) {
  const [filters, setFilters] = useState(() => historyFilters(location.search))
  const [retry, setRetry] = useState(0)
  const [catalogRetry, setCatalogRetry] = useState(0)
  const catalog = useRecommendationRead(() => loadChoices(query => listItems(storeId, query)), [storeId, catalogRetry])
  const detailId = /\/history\/([1-9]\d*)$/.exec(location.pathname)?.[1]
  const invalid = filters.fromDate && filters.toDate && filters.fromDate > filters.toDate
  const state = useRecommendationRead(signal => invalid ? Promise.resolve(null) : detailId ? getRecommendation(storeId, detailId, signal) : listRecommendations(storeId, { ...filters, size: 20 }, signal), [storeId, detailId, filters, retry, invalid])
  const base = `/stores/${storeId}/recommendations/history`
  const query = historyQuery(filters)
  function change(next) {
    setFilters(next)
    history.replaceState(null, '', `${base}?${historyQuery(next)}`)
  }
  const names = new Map(catalog.data?.map(item => [String(item.id), item.name]))
  const itemName = itemId => names.get(String(itemId)) ?? `품목 #${itemId}`
  return <section className="min-w-0 space-y-5">
    <h1 className="page-title">추천 이력{detailId ? ' 상세' : ''}</h1>
    <a className="inline-block underline" href={detailId ? `${base}?${query}` : `/stores/${storeId}/recommendations`}>{detailId ? '목록으로 돌아가기' : '발주 추천으로'}</a>
    <RecommendationReadStatus state={catalog} account={account} retry={() => setCatalogRetry(value => value + 1)} />
    {!detailId && <div className="panel grid gap-4 sm:grid-cols-3" aria-label="추천 이력 필터">
      <label className="grid gap-1 text-sm font-semibold">품목<select className="rounded-lg border p-2" value={filters.itemId} onChange={event => change({ ...filters, itemId: event.target.value, page: 0 })}>
        <option value="">전체 품목</option>
        {filters.itemId && !names.has(filters.itemId) && <option value={filters.itemId}>품목 #{filters.itemId}</option>}
        {catalog.data?.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
      </select></label>
      {['fromDate', 'toDate'].map((name, index) => <TextField key={name} label={index ? '기간 종료일' : '기간 시작일'} type="date" value={filters[name]} onChange={event => change({ ...filters, [name]: event.target.value, page: 0 })} />)}
    </div>}
    {invalid ? <StatusMessage error>시작일은 종료일보다 늦을 수 없습니다.</StatusMessage> : <RecommendationReadStatus state={state} account={account} retry={() => setRetry(value => value + 1)} />}
    {detailId && state.data && <><StatusMessage>저장 당시의 수량·단위·설정·계산 근거와 설명입니다. 품목 이름은 현재 표시 이름이며 삭제된 품목은 식별자로 표시합니다.</StatusMessage><RecommendationResult result={state.data} itemName={itemName(state.data.itemId)} /></>}
    {!detailId && state.data && <>
      {!state.data.items.length ? <StatusMessage>조건에 맞는 추천 이력이 없습니다.</StatusMessage> : <div className="panel overflow-x-auto"><table className="w-full text-left text-sm"><caption className="sr-only">저장된 추천 이력</caption>
        <thead><tr><th>품목</th><th>산정 시각 (한국)</th><th>대상 월</th><th>권장 추가 발주량</th><th>상세</th></tr></thead>
        <tbody>{state.data.items.map((row, index) => <tr className="border-t" key={row.id ?? index}><td className="p-2">{itemName(row.itemId)}</td><td>{new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'short' }).format(new Date(row.calculatedAt))}</td><td>{row.targetMonth}</td><td>{row.recommendedQuantity === null ? `— · ${row.explanation}` : `${format(row.recommendedQuantity)} ${row.unit}`}</td><td>{row.id ? <a className="underline" href={`${base}/${row.id}?${query}`}>상세 보기</a> : '저장된 상세 없음'}</td></tr>)}</tbody>
      </table></div>}
      <nav className="flex flex-wrap items-center gap-3" aria-label="추천 이력 페이지">
        <Button secondary disabled={filters.page === 0} onClick={() => change({ ...filters, page: filters.page - 1 })}>이전</Button>
        <span>{filters.page + 1} 페이지 · 총 {format(state.data.totalElements)}건</span>
        <Button secondary disabled={BigInt(filters.page + 1) * BigInt(state.data.size) >= BigInt(state.data.totalElements)} onClick={() => change({ ...filters, page: filters.page + 1 })}>다음</Button>
      </nav>
    </>}
  </section>
}
