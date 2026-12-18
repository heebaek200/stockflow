import { formatTurnoverMetric as format } from '../../api/turnoverJson.js'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'

export const sources = { STORE_HISTORY: '매장 소비 이력', AREA_REFERENCE: '상권 참고량', NONE: '산출 불가' }
const days = { WEEKDAY: '평일', WEEKEND: '주말', PUBLIC_HOLIDAY: '공휴일' }
const warnings = {
  AREA_ESTIMATE: '상권 참고량을 사용한 추정치입니다. 매장 소비 이력이 충분해지면 매장 이력을 사용합니다.',
  PRE_RECEIPT_SHORTAGE: '예정 입고일 전에 재고 부족이 예상됩니다. 입고 일정을 확인해 주세요.',
  EXPIRY_RISK: '권장량이 유통기한 내 예상 소모량을 초과해 과잉·폐기 위험이 있습니다.',
}
const forecast = { DAILY_AVERAGE: '일평균', MONTHLY_AVERAGE: '월평균' }
const safety = { DAILY_CONSUMPTION_PERCENT: '일평균 예상 소모량', LEAD_TIME_CONSUMPTION_PERCENT: '납품 소요 기간 예상 소모량' }

/** 서버의 각 수량을 독립적으로 표시하며 합계·권장량·비율을 다시 계산하지 않는다. */
export function RecommendationResult({ result, itemName }) {
  const { calculation: c, unit } = result
  const unavailable = result.recommendedQuantity === null
  return <section className="min-w-0 space-y-5" aria-label="발주 추천 결과">
    <div className="panel min-w-0 space-y-3">
      <div><h2 className="text-xl font-bold">커버 기간 권장 추가 발주량</h2>
        <p className="mt-1 break-all text-sm">{itemName} · 예정 입고일 {result.expectedReceiptOn} · 기준 단위 {unit}</p></div>
      <p className="break-all text-3xl font-bold text-[#204d35]" aria-label="권장 추가 발주량">{unavailable ? '—' : `${format(result.recommendedQuantity)} ${unit}`}</p>
      {unavailable ? <StatusMessage>산출 불가 · 아래 서버 기본 설명에서 사유를 확인해 주세요.</StatusMessage>
        : <p className="text-sm">예정 입고일부터 {c?.settings.coverageDays}일을 커버하는 추가 발주 권장량입니다. 다음 달 전체 수요나 실제 발주 기록과는 별개입니다.{String(result.recommendedQuantity) === '0' && ' 현재 조건에서는 추가 발주가 필요하지 않습니다.'}</p>}
      <p className="text-sm">출처: <strong>{sources[result.sourceType] ?? result.sourceType}</strong></p>
      {c?.sourceKey && <p className="break-all text-sm">상권 자료 출처: {c.sourceKey}</p>}
      <p className="break-all text-xs text-[#5d6f62]">산정 시각 (한국): <time dateTime={result.calculatedAt} title={result.calculatedAt}>{new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'medium' }).format(new Date(result.calculatedAt))}</time></p>
      <div className="space-y-2" aria-label="추천 경고">{result.warnings.map(code => <StatusMessage key={code} error>{warnings[code] ?? code}</StatusMessage>)}</div>
    </div>
    <section className="panel min-w-0 space-y-3" aria-label="다음 달 수요 계획">
      <h2 className="text-xl font-bold">{result.targetMonth} 수요 계획</h2>
      <p className="text-sm">다음 달 전체의 날짜 유형별 예상 소모량입니다. 커버 기간의 권장 추가 발주량과 구분해 확인하세요.</p>
      {!result.dayTypeDemands.length ? <p>수요 계획을 산출할 수 없습니다.</p>
        : <dl className="grid min-w-0 gap-3 sm:grid-cols-3">{result.dayTypeDemands.map(row => <div key={row.dayType} className="min-w-0 rounded-xl bg-[#edf1ec] p-4">
          <dt className="text-sm">{days[row.dayType] ?? row.dayType}</dt><dd className="mt-1 break-all text-lg font-semibold">{format(row.estimatedQuantity)} {unit}</dd>
        </div>)}</dl>}
    </section>
    {c && <section className="panel min-w-0 space-y-4" aria-label="서버 계산 근거">
      <h2 className="text-xl font-bold">계산 근거</h2>
      <dl className="grid min-w-0 gap-3 sm:grid-cols-2">
        {[
          ['산정 당시 현재고', c.currentStock, unit], ['커버 기간 예상 소모량', c.expectedCoverageConsumption, unit],
          ['입고일 시작 예상 가용재고', c.expectedAvailableStock, unit], ['안전재고량', c.safetyStock, unit],
          ['소비 관측 일수', c.observedDays, '일'], ['실입고 횟수', c.receiptCount, '회'],
        ].map(([label, value, suffix]) => <Metric key={label} label={label} value={`${format(value)} ${suffix}`} />)}
      </dl>
      <details className="min-w-0 rounded-xl border border-[#dce4dc] p-4"><summary className="cursor-pointer font-semibold">산정에 사용한 품목 설정</summary>
        <dl className="mt-4 grid min-w-0 gap-3 sm:grid-cols-2">
          {[
            ['소비량 참조 기간', c.settings.lookbackDays, '일'], ['커버 기간', c.settings.coverageDays, '일'],
            ['납품 소요 기간', c.settings.leadTimeDays, '일'], ['유통기한', c.settings.shelfLifeDays, '일'],
            ['안전재고 비율 (0~1)', c.settings.safetyStockRate, ''], ['최소 주문 수량', c.settings.minimumOrderQuantity, unit], ['발주 단위', c.settings.orderMultiple, unit],
          ].map(([label, value, suffix]) => <Metric key={label} label={label} value={value === null ? '미설정' : `${format(value)} ${suffix}`} />)}
          <Metric label="예상 소모량 평균 기준" value={forecast[c.settings.forecastBasis] ?? c.settings.forecastBasis} />
          <Metric label="안전재고 기준" value={safety[c.settings.safetyStockBasis] ?? c.settings.safetyStockBasis} />
        </dl>
      </details>
    </section>}
    <section className="panel min-w-0 space-y-3" aria-label="서버 기본 설명"><h2 className="text-xl font-bold">서버 기본 설명</h2><p className="whitespace-pre-wrap [overflow-wrap:anywhere]">{result.explanation}</p></section>
    <section className="panel min-w-0 space-y-3" aria-label="AI 설명"><h2 className="text-xl font-bold">AI 설명</h2>
      {result.aiExplanation ? <p className="whitespace-pre-wrap [overflow-wrap:anywhere]">{result.aiExplanation}</p>
        : <StatusMessage>AI 설명을 제공할 수 없습니다. {unavailable ? '서버 기본 설명에서 산출 불가 사유를 확인해 주세요.' : '서버 기본 설명과 산출된 수량·계산 근거를 확인해 주세요.'}</StatusMessage>}
    </section>
  </section>
}

function Metric({ label, value }) {
  return <div className="min-w-0"><dt className="text-sm text-[#5d6f62]">{label}</dt><dd className="mt-1 break-all font-semibold">{value}</dd></div>
}
