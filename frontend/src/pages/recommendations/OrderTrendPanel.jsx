import { useState } from 'react'
import { getOrderTrend } from '../../api/recommendationApi.js'
import { formatTurnoverMetric as format } from '../../api/turnoverJson.js'
import { MonthlyBarChart } from '../../components/charts/MonthlyBarChart.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { koreaBusinessDate } from '../stores/recommendationSettingsState.js'
import { validateTrendRange } from './recommendationReadState.js'
import { useRecommendationRead } from './useRecommendationRead.js'
import { RecommendationReadStatus } from './RecommendationReadStatus.jsx'

export function OrderTrendPanel({ storeId, account, items, recommendation }) {
  const [selection, setSelection] = useState('')
  const itemId = selection || String(items?.[0]?.id ?? '')
  return <section className="panel min-w-0 space-y-4" aria-label="월별 실제 발주량">
    <h2 className="text-xl font-bold">월별 실제 발주량</h2>
    <label className="grid gap-1 text-sm">발주 추세 품목<select className="rounded-lg border p-2" value={itemId} onChange={event => setSelection(event.target.value)}>
      {!items?.length && <option value="">조회할 품목이 없습니다</option>}
      {items?.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
    </select></label>
    {itemId && <Trend key={itemId} {...{ storeId, account, itemId, recommendation }} />}
    <a className="text-sm underline" href={`/stores/${storeId}/orders`}>실제 발주 기록 보기</a>
  </section>
}

function Trend({ storeId, itemId, account, recommendation }) {
  const [range, setRange] = useState({ fromMonth: '', toMonth: '' })
  const [retry, setRetry] = useState(0)
  const currentMonth = koreaBusinessDate().slice(0, 7)
  const error = validateTrendRange(range, currentMonth)
  const state = useRecommendationRead(signal => error ? Promise.resolve(null) : getOrderTrend(storeId, itemId, range, signal), [storeId, itemId, range, retry, error])
  const data = state.data
  const result = String(recommendation?.itemId) === itemId ? recommendation : null
  return <div className="min-w-0 space-y-4">
    <div className="grid gap-3 sm:grid-cols-2">{['fromMonth', 'toMonth'].map((name, index) => <TextField key={name} label={index ? '종료 월' : '시작 월'} name={name} type="month" max={currentMonth} value={range[name]} onChange={event => setRange(previous => ({ ...previous, [name]: event.target.value }))} />)}</div>
    <p className="text-sm">기본 이번 달 포함 최근 6개월 · 시작·종료 월 포함 최대 24개월 · 한국 업무 월 기준</p>
    <Button secondary onClick={() => setRange({ fromMonth: '', toMonth: '' })}>최근 6개월</Button>
    {error ? <StatusMessage error>{error}</StatusMessage> : <RecommendationReadStatus state={state} account={account} retry={() => setRetry(value => value + 1)} />}
    {state.error?.code === 'VALIDATION_FAILED' && <StatusMessage error>발주 단위 혼합·누락 또는 월 합계 범위 문제로 조회하지 못할 수 있습니다. 위 서버 오류 사유를 확인하고 조회 기간을 변경해 주세요.</StatusMessage>}
    {data && <>
      <MonthlyBarChart labels={data.actualOrders.map(row => row.month)} values={data.actualOrders.map(row => row.quantity)} title="실제 발주량" unit={data.unit} currentMonth={currentMonth} />
      <p className="text-sm">발주 당시 저장 단위: {data.unit} · 발주 없는 기간은 현재 품목 단위 · 현재 월은 집계 중</p>
      <div className="overflow-x-auto"><table className="w-full text-left text-sm"><caption className="sr-only">월별 실제 발주량 상세</caption><thead><tr><th>월</th><th>실제 발주량</th></tr></thead><tbody>{data.actualOrders.map(row => <tr key={row.month}><th>{row.month}{row.month === currentMonth && ' · 집계 중'}</th><td>{format(row.quantity)} {data.unit}</td></tr>)}</tbody></table></div>
    </>}
    <div className="rounded-lg border border-dashed p-4" aria-label="다음 달 권장 추가 발주량"><h3 className="font-bold">다음 달 권장 추가 발주량 · 실제 발주와 별도</h3>
      {result ? <><p>{result.targetMonth}: {result.recommendedQuantity === null ? '—' : `${format(result.recommendedQuantity)} ${result.unit}`}</p><p className="text-sm">예정 입고일 {result.expectedReceiptOn}부터의 커버 기간 권장량입니다.</p>{result.recommendedQuantity === null && <StatusMessage>{result.explanation}</StatusMessage>}</>
        : <p className="text-sm">위 추천 요청에서 이 품목을 산정하면 권장 추가 발주량을 확인할 수 있습니다.</p>}
    </div>
  </div>
}
