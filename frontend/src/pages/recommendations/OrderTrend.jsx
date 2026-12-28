import { useMemo, useState } from 'react'
import { getOrderTrend } from '../../api/recommendationApi.js'
import { formatTurnoverMetric as format } from '../../api/turnoverJson.js'
import { MonthlyBarChart } from '../../components/charts/MonthlyBarChart.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { recentMonths } from '../stores/dashboardState.js'
import { useRecommendationRead } from './useRecommendationRead.js'
import { formatAmount, unitLabels } from '../items/itemDisplay.js'

/** 월 입력을 텍스트로 처리하는 브라우저에서도 API의 한국 업무 월 범위를 적용한다. */
function rangeError({ fromMonth, toMonth }, currentMonth) {
  const month = /^[1-9][0-9]{3}-(0[1-9]|1[0-2])$/
  if (!month.test(fromMonth) || !month.test(toMonth)) return '시작 월과 종료 월은 1000-01부터 YYYY-MM 형식으로 입력해 주세요.'
  if (fromMonth > currentMonth || toMonth > currentMonth) return '이번 달 이후의 발주 추세는 조회할 수 없습니다.'
  if (fromMonth > toMonth) return '시작 월은 종료 월보다 늦을 수 없습니다.'
  const months = (Number(toMonth.slice(0, 4)) - Number(fromMonth.slice(0, 4))) * 12
    + Number(toMonth.slice(5)) - Number(fromMonth.slice(5))
  return months >= 24 ? '발주 추세는 최대 24개월까지 조회할 수 있습니다.' : ''
}

/** 발주 당시의 단위와 추천 단위가 다를 수 있으므로 별도 영역에 표시한다. */
export function OrderTrend({ storeId, item, result }) {
  const currentMonth = recentMonths().toMonth
  const [range, setRange] = useState(() => recentMonths())
  const [draft, setDraft] = useState(range)
  const query = useMemo(() => ({ ...range, itemId: item.id }), [range, item.id])
  const { data, pending, error, retry } = useRecommendationRead(getOrderTrend, storeId, query)
  const change = event => setDraft({ ...draft, [event.target.name]: event.target.value })
  const invalid = rangeError(draft, currentMonth)
  return <div className="min-w-0 space-y-4">
    <p className="break-all font-semibold">{item.name} · {range.fromMonth} ~ {range.toMonth}</p>
    <p className="text-sm text-muted">이번 달까지 최대 24개월을 조회할 수 있습니다. 발주가 없는 달은 0으로 표시합니다.</p>
    <form aria-label="발주 추세 기간" className="trend-period" onSubmit={event => {
      event.preventDefault()
      if (invalid) return
      if (draft.fromMonth === range.fromMonth && draft.toMonth === range.toMonth) retry()
      else setRange(draft)
    }}>
      <TextField type="month" label="시작 월" name="fromMonth" min="1000-01" max={currentMonth} required value={draft.fromMonth} onChange={change} />
      <TextField type="month" label="종료 월" name="toMonth" min="1000-01" max={currentMonth} required value={draft.toMonth} onChange={change} />
      <Button type="submit" secondary disabled={Boolean(invalid)}>발주 추세 조회</Button>
    </form>
    {invalid && <StatusMessage error>{invalid}</StatusMessage>}
    {pending && <StatusMessage kind="loading">월별 발주량을 조회하고 있습니다.</StatusMessage>}
    {error && <div className="space-y-2">
      <FormError error={error} />
      {Object.values(error.fields ?? {}).map(message => <p key={message}>{message}</p>)}
      {error.fields?.itemId && <p>같은 단위로 발주한 기간으로 변경해 다시 조회해 주세요.</p>}
    </div>}
    {data && <ActualOrders data={data} currentMonth={currentMonth} />}
    {result && <section aria-label="발주 추세의 권장 추가 발주량" className="rounded-control bg-highlight p-4 [overflow-wrap:anywhere]">
      <h3 className="font-semibold">권장 추가 발주량</h3>
      <p className="text-xl font-bold">{result.recommendedQuantity === null ? '—' : `${format(result.recommendedQuantity)} ${result.unit}`}</p>
      <p className="text-sm">{result.recommendedQuantity === null ? result.explanation : `예정 입고일 ${result.expectedReceiptOn}부터 ${result.calculation.settings.coverageDays}일간 필요한 수량입니다.`}</p>
      <p className="text-sm">수요 계획 대상 월 · {result.targetMonth}</p>
    </section>}
  </div>
}

/** 차트 좌표와 별개로 월별 원본 정수를 표에 표시한다. */
function ActualOrders({ data, currentMonth }) {
  const { actualOrders, unit } = data
  const displayUnit = unitLabels[unit] ?? unit
  const labels = useMemo(() => actualOrders.map(row => row.month), [actualOrders])
  const values = useMemo(() => actualOrders.map(row => row.quantity), [actualOrders])
  return <>
    {values.every(value => value === '0') && <StatusMessage kind="empty">조회 기간에 실제 발주 기록이 없습니다.</StatusMessage>}
    <div className="trend-values">
      <MonthlyBarChart labels={labels} values={values} title="실제 발주량" unit={displayUnit} currentMonth={currentMonth} />
      <table className="w-full table-fixed text-right text-sm tabular-nums">
        <caption className="sr-only">월별 실제 발주량 상세</caption>
        <thead><tr><th scope="col" className="text-left">발주 월</th><th scope="col">실제 발주량 ({displayUnit})</th></tr></thead>
        <tbody>{actualOrders.map(({ month, quantity }) => <tr key={month} className="border-t border-line">
          <th scope="row" className="py-2 text-left font-medium">{month}{month === currentMonth && ' · 집계 중'}</th>
          <td className="break-all">{formatAmount(quantity, unit)}</td>
        </tr>)}</tbody>
      </table>
    </div>
  </>
}
