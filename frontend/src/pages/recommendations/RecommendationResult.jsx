import { useEffect, useRef } from 'react'
import { ItemGlyph } from '../items/ItemGlyph.jsx'
import { unitLabels } from '../items/itemDisplay.js'
import { formatTurnoverMetric as format } from '../../api/turnoverJson.js'
import { StatusBadge, StatusMessage } from '../../components/ui/StatusMessage.jsx'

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
export function RecommendationResult({ result, itemName, historical = false }) {
  const { calculation: c } = result
  const unit = unitLabels[result.unit] ?? result.unit
  const unavailable = result.recommendedQuantity === null
  const summary = useRef(null)
  useEffect(() => {
    // 과거 이력은 펼친 행의 버튼에서 계속 조작할 수 있도록 포커스를 유지한다.
    if (historical) return
    // 모바일에서는 입력 카드 아래에 생긴 결과를 바로 읽을 수 있게 한다.
    summary.current?.focus({ preventScroll: true })
    summary.current?.scrollIntoView?.({ block: 'nearest' })
  }, [result, historical])

  return <section className="recommendation-result" aria-label="발주 추천 결과">
    <div className="recommendation-summary" ref={summary} tabIndex={-1}>
      <div className="flex flex-wrap items-center gap-2">
        <ItemGlyph name={itemName} /><strong className="min-w-0 flex-1">{itemName}</strong>
        <StatusBadge kind={unavailable ? 'warning' : 'success'}>출처 {sources[result.sourceType] ?? result.sourceType}</StatusBadge>
      </div>
      <h3>커버 기간 권장 추가 발주량</h3>
      <p className="text-3xl font-extrabold tracking-tight text-accent" aria-label="권장 추가 발주량">
        {unavailable ? '—' : `${format(result.recommendedQuantity)} ${unit}`}
      </p>
      <p className="text-[13px] text-muted">예정 입고일 {result.expectedReceiptOn}{c && `부터 ${c.settings.coverageDays}일 기준`}
        {historical && ` · 산정 당시 기준 단위 ${result.unit}`}</p>
      {unavailable && <p>산출 불가 · 서버 기본 설명에서 사유를 확인해 주세요.</p>}
      {String(result.recommendedQuantity) === '0' && <p>현재 조건에서는 추가 발주가 필요하지 않습니다.</p>}
    </div>
    {result.warnings.length > 0 && <div className="grid gap-2" aria-label="추천 경고">
      {result.warnings.map(code => <StatusMessage key={code} warning>{warnings[code] ?? code}</StatusMessage>)}
    </div>}
    {c && <section aria-label="서버 계산 근거">
      <h3>계산 근거</h3>
      <dl className="recommendation-facts">
        {[
          ['산정 당시 현재고', c.currentStock, unit], ['커버 기간 예상 소모량', c.expectedCoverageConsumption, unit],
          ['입고일 시작 예상 가용재고', c.expectedAvailableStock, unit], ['안전재고량', c.safetyStock, unit],
          ['소비 관측 일수', c.observedDays, '일'], ['실입고 횟수', c.receiptCount, '회'],
        ].map(([label, value, suffix]) => <Metric key={label} label={label} value={`${format(value)} ${suffix}`} />)}
      </dl>
      <details className="entry-revision"><summary>산정에 사용한 품목 설정<span aria-hidden="true">＋</span></summary>
        <dl className="recommendation-facts border-t border-line px-3 pb-3">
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
    <section aria-label="다음 달 수요 계획">
      <h3>{result.targetMonth} 수요 계획</h3>
      <p className="text-[13px] text-muted">다음 달 전체의 날짜 유형별 예상 소모량입니다.</p>
      {!result.dayTypeDemands.length ? <p>수요 계획을 산출할 수 없습니다.</p>
        : <dl className="recommendation-days">{result.dayTypeDemands.map(row =>
          <Metric key={row.dayType} label={days[row.dayType] ?? row.dayType} value={`${format(row.estimatedQuantity)} ${unit}`} />)}</dl>}
    </section>
    <section aria-label="서버 기본 설명">
      <h3>서버 기본 설명</h3>
      <p className="whitespace-pre-wrap">{result.explanation}</p>
      {c?.sourceKey && <p className="text-[13px] text-muted">상권 자료 출처 {c.sourceKey}</p>}
    </section>
    <section aria-label="AI 설명">
      <h3>AI 설명</h3>
      {result.aiExplanation ? <p className="whitespace-pre-wrap">{result.aiExplanation}</p>
        : <StatusMessage warning>AI 설명을 제공할 수 없습니다. {unavailable ? '서버 기본 설명에서 산출 불가 사유를 확인해 주세요.' : '서버 기본 설명과 산출된 수량·계산 근거를 확인해 주세요.'}</StatusMessage>}
    </section>
    <p className="text-xs text-muted">산정 시각 (한국) <time dateTime={result.calculatedAt} title={result.calculatedAt}>
      {new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'medium' }).format(new Date(result.calculatedAt))}
    </time></p>
  </section>
}

function Metric({ label, value }) {
  return <div><dt>{label}</dt><dd>{value}</dd></div>
}
