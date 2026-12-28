import { t } from '../../i18n/index.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'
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

/** 월 입력을 텍스트로 처리하는 브라우저에서도 API의 한국 업무 월 범위를 적용한다. */
function rangeError({ fromMonth, toMonth }, currentMonth) {
  const month = /^[1-9][0-9]{3}-(0[1-9]|1[0-2])$/
  if (!month.test(fromMonth) || !month.test(toMonth)) return t("ordertrend.enterStartAndEndMonthsAsYyyyMmFrom")
  if (fromMonth > currentMonth || toMonth > currentMonth) return t("ordertrend.orderTrendsAfterTheCurrentMonthAreUnavailable")
  if (fromMonth > toMonth) return t("ordertrend.startMonthCannotBeAfterEndMonth")
  const months = (Number(toMonth.slice(0, 4)) - Number(fromMonth.slice(0, 4))) * 12
    + Number(toMonth.slice(5)) - Number(fromMonth.slice(5))
  return months >= 24 ? t("ordertrend.orderTrendsAreAvailableForUpTo24Months") : ''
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
    <p className="break-all font-semibold"><TranslatedItemName item={item} /> · {range.fromMonth} ~ {range.toMonth}</p>
    <p className="text-sm text-muted">{t("ordertrend.queryUpTo24MonthsThroughThisMonthMonths")}</p>
    <form aria-label={t("ordertrend.orderTrendPeriod")} className="trend-period" onSubmit={event => {
      event.preventDefault()
      if (invalid) return
      if (draft.fromMonth === range.fromMonth && draft.toMonth === range.toMonth) retry()
      else setRange(draft)
    }}>
      <TextField type="month" label={t("ordertrend.startMonth")} name="fromMonth" min="1000-01" max={currentMonth} required value={draft.fromMonth} onChange={change} />
      <TextField type="month" label={t("ordertrend.endMonth")} name="toMonth" min="1000-01" max={currentMonth} required value={draft.toMonth} onChange={change} />
      <Button type="submit" secondary disabled={Boolean(invalid)}>{t("ordertrend.loadOrderTrend")}</Button>
    </form>
    {invalid && <StatusMessage error>{invalid}</StatusMessage>}
    {pending && <StatusMessage kind="loading">{t("ordertrend.loadingMonthlyOrderQuantities")}</StatusMessage>}
    {error && <div className="space-y-2">
      <FormError error={error} />
      {Object.values(error.fields ?? {}).map(message => <p key={message}>{message}</p>)}
      {error.fields?.itemId && <p>{t("ordertrend.selectAPeriodWithOrdersInTheSameUnit")}</p>}
    </div>}
    {data && <ActualOrders data={data} currentMonth={currentMonth} />}
    {result && <section aria-label={t("ordertrend.recommendedAdditionalOrderInTrend")} className="rounded-control bg-highlight p-4 [overflow-wrap:anywhere]">
      <h3 className="font-semibold">{t("ordertrend.recommendedAdditionalOrder")}</h3>
      <p className="text-xl font-bold">{result.recommendedQuantity === null ? '—' : `${format(result.recommendedQuantity)} ${result.unit}`}</p>
      <p className="text-sm">{result.recommendedQuantity === null ? result.explanation : t("ordertrend.quantityNeededForDaysStartingOnThePlannedReceipt", { v0: result.expectedReceiptOn, v1: result.calculation.settings.coverageDays })}</p>
      <p className="text-sm">{t("ordertrend.demandPlanningMonth") + " "}{result.targetMonth}</p>
    </section>}
  </div>
}

/** 차트 좌표와 별개로 월별 원본 정수를 표에 표시한다. */
function ActualOrders({ data, currentMonth }) {
  const { actualOrders, unit } = data
  const labels = useMemo(() => actualOrders.map(row => row.month), [actualOrders])
  const values = useMemo(() => actualOrders.map(row => row.quantity), [actualOrders])
  return <>
    {values.every(value => value === '0') && <StatusMessage kind="empty">{t("ordertrend.noActualOrdersInTheSelectedPeriod")}</StatusMessage>}
    <div className="trend-values">
      <MonthlyBarChart labels={labels} values={values} title={t("ordertrend.actualOrderQuantity")} unit={unit} currentMonth={currentMonth} />
      <table className="w-full table-fixed text-right text-sm tabular-nums">
        <caption className="sr-only">{t("ordertrend.monthlyActualOrderDetails")}</caption>
        <thead><tr><th scope="col" className="text-left">{t("ordertrend.orderMonth")}</th><th scope="col">{t("ordertrend.actualOrderQuantityContext660")}{unit})</th></tr></thead>
        <tbody>{actualOrders.map(({ month, quantity }) => <tr key={month} className="border-t border-line">
          <th scope="row" className="py-2 text-left font-medium">{month}{month === currentMonth && " " + t("monthlybarchart.aggregating")}</th>
          <td className="break-all">{format(quantity)} {unit}</td>
        </tr>)}</tbody>
      </table>
    </div>
  </>
}
