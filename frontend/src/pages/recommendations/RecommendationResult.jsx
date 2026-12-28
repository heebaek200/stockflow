import { localizedDateTimeFormat } from "../../i18n/format.js"
import { catalog, fixed } from '../../i18n/catalog.js'
import { useEffect, useRef } from 'react'
import { useRecommendationLanguage } from '../../i18n/useRecommendationLanguage.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'
import { t } from '../../i18n/index.js'
import { ItemGlyph } from '../items/ItemGlyph.jsx'
import { unitLabels } from '../items/itemDisplay.js'
import { formatTurnoverMetric as format } from '../../api/turnoverJson.js'
import { StatusBadge, StatusMessage } from '../../components/ui/StatusMessage.jsx'

export const sources = catalog({ STORE_HISTORY: fixed("recommendationresult.storeConsumptionHistory"), AREA_REFERENCE: fixed("recommendationresult.areaReferenceConsumption"), NONE: fixed("recommendationresult.unavailableCalculation") })
const days = catalog({ WEEKDAY: fixed("recommendationresult.weekday"), WEEKEND: fixed("recommendationresult.weekend"), PUBLIC_HOLIDAY: fixed("recommendationresult.publicHoliday") })
const warnings = catalog({
  AREA_ESTIMATE: fixed("recommendationresult.estimateFromAreaReferenceDataStoreHistoryWillBe"),
  PRE_RECEIPT_SHORTAGE: fixed("recommendationresult.stockMayRunOutBeforeThePlannedReceiptDate"),
  EXPIRY_RISK: fixed("recommendationresult.recommendedQuantityExceedsExpectedConsumptionWithinShelfLifeRisking"),
})
const forecast = catalog({ DAILY_AVERAGE: fixed("recommendationresult.dailyAverage"), MONTHLY_AVERAGE: fixed("recommendationresult.monthlyAverage") })
const safety = catalog({ DAILY_CONSUMPTION_PERCENT: fixed("recommendationresult.expectedDailyAverageConsumption"), LEAD_TIME_CONSUMPTION_PERCENT: fixed("recommendationresult.expectedLeadTimeConsumption") })

/** 서버의 각 수량을 독립적으로 표시하며 합계·권장량·비율을 다시 계산하지 않는다. */
export function RecommendationResult({ result, itemName, historical = false }) {
  const localized = useRecommendationLanguage(result)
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

  if (localized.error && [401,403,404].includes(localized.error.status)) return <StatusMessage error>{t('translation.accessChanged')}</StatusMessage>
  return <section className="recommendation-result" aria-label={t("recommendationresult.orderRecommendationResult")}>
    <div className="recommendation-summary" ref={summary} tabIndex={-1}>
      <div className="flex flex-wrap items-center gap-2">
        <ItemGlyph name={itemName} /><strong className="min-w-0 flex-1"><TranslatedItemName item={{ id: result.itemId, name: result.itemName ?? itemName }} displayName={itemName} /></strong>
        <StatusBadge kind={unavailable ? 'warning' : 'success'}>{t("recommendationresult.source") + " "}{sources[result.sourceType] ?? result.sourceType}</StatusBadge>
      </div>
      <h3>{t("recommendationresult.recommendedAdditionalOrderForCoveragePeriod")}</h3>
      <p className="text-3xl font-extrabold tracking-tight text-accent" aria-label={t("ordertrend.recommendedAdditionalOrder")}>
        {unavailable ? '—' : `${format(result.recommendedQuantity)} ${unit}`}
      </p>
      <p className="text-[13px] text-muted">{t("recommendationresult.plannedReceiptDate") + " "}{result.expectedReceiptOn}{c && t("recommendationresult.basedOnDaysFrom", { v0: c.settings.coverageDays })}
        {historical && t("recommendationresult.calculationTimeBaseUnit", { v0: result.unit })}</p>
      {unavailable && <p>{t("recommendationresult.unableToCalculateSeeTheServerExplanationForThe")}</p>}
      {String(result.recommendedQuantity) === '0' && <p>{t("recommendationresult.noAdditionalOrderIsNeededUnderCurrentConditions")}</p>}
    </div>
    {result.warnings.length > 0 && <div className="grid gap-2" aria-label={t("recommendationresult.recommendationWarnings")}>
      {result.warnings.map(code => <StatusMessage key={code} warning>{warnings[code] ?? code}</StatusMessage>)}
    </div>}
    {c && <section aria-label={t("recommendationresult.serverCalculationBasis")}>
      <h3>{t("recommendationresult.calculationBasis")}</h3>
      <dl className="recommendation-facts">
        {[
          [t("recommendationresult.stockAtCalculationTime"), c.currentStock, unit], [t("recommendationresult.expectedCoveragePeriodConsumption"), c.expectedCoverageConsumption, unit],
          [t("recommendationresult.expectedAvailableStockAtReceiptStart"), c.expectedAvailableStock, unit], [t("recommendationresult.safetyStockQuantity"), c.safetyStock, unit],
          [t("recommendationresult.consumptionObservationDays"), c.observedDays, t("paymentsmoketest.days")], [t("recommendationresult.actualReceiptCount"), c.receiptCount, t("recommendationresult.times")],
        ].map(([label, value, suffix]) => <Metric key={label} label={label} value={`${format(value)} ${suffix}`} />)}
      </dl>
      <details className="entry-revision"><summary>{t("recommendationresult.itemSettingsUsedForCalculation")}<span aria-hidden="true">＋</span></summary>
        <dl className="recommendation-facts border-t border-line px-3 pb-3">
          {[
            [t("recommendationresult.consumptionLookbackPeriod"), c.settings.lookbackDays, t("paymentsmoketest.days")], [t("recommendationresult.coveragePeriod"), c.settings.coverageDays, t("paymentsmoketest.days")],
            [t("recommendationresult.deliveryLeadTime"), c.settings.leadTimeDays, t("paymentsmoketest.days")], [t("recommendationresult.shelfLife"), c.settings.shelfLifeDays, t("paymentsmoketest.days")],
            [t("recommendationresult.safetyStockRatio01"), c.settings.safetyStockRate, ''], [t("recommendationresult.minimumOrderQuantity"), c.settings.minimumOrderQuantity, unit], [t("recommendationresult.orderMultiple"), c.settings.orderMultiple, unit],
          ].map(([label, value, suffix]) => <Metric key={label} label={label} value={value === null ? t("itemstockpanel.notSet") : `${format(value)} ${suffix}`} />)}
          <Metric label={t("recommendationresult.consumptionAverageBasis")} value={forecast[c.settings.forecastBasis] ?? c.settings.forecastBasis} />
          <Metric label={t("recommendationresult.safetyStockBasis")} value={safety[c.settings.safetyStockBasis] ?? c.settings.safetyStockBasis} />
        </dl>
      </details>
    </section>}
    <section aria-label={t("recommendationresult.nextMonthDemandPlan")}>
      <h3>{result.targetMonth}{" " + t("recommendationresult.demandPlan")}</h3>
      <p className="text-[13px] text-muted">{t("recommendationresult.expectedConsumptionByDayTypeForTheEntireNext")}</p>
      {!result.dayTypeDemands.length ? <p>{t("recommendationresult.unableToCalculateTheDemandPlan")}</p>
        : <dl className="recommendation-days">{result.dayTypeDemands.map(row =>
          <Metric key={row.dayType} label={days[row.dayType] ?? row.dayType} value={`${format(row.estimatedQuantity)} ${unit}`} />)}</dl>}
    </section>
    <section aria-label={t("recommendationresult.serverExplanation")}>
      <h3>{t("recommendationresult.serverExplanation")}</h3>
      <p className="whitespace-pre-wrap">{localized.data?.localizedExplanation ?? result.aiExplanation ?? result.explanation}</p>
      {(localized.data?.explanationFallback || localized.error) && <StatusMessage warning>{t('recommendation.originalFallback')}</StatusMessage>}
      <details><summary>{t('translation.showOriginal')}</summary><p className="whitespace-pre-wrap">{result.explanation}</p></details>
      {c?.sourceKey && <p className="text-[13px] text-muted">{t("recommendationresult.areaDataSource") + " "}{c.sourceKey}</p>}
    </section>
    <section aria-label={t("recommendationresult.aiExplanation")}>
      <h3>{t("recommendationresult.aiExplanation")}</h3>
      {result.aiExplanation ? <p className="whitespace-pre-wrap">{result.aiExplanation}</p>
        : <StatusMessage warning>{t("recommendationresult.aiExplanationIsUnavailable") + " "}{unavailable ? t("recommendationresult.seeTheServerExplanationForWhyCalculationIsUnavailable") : t("recommendationresult.checkTheServerExplanationCalculatedQuantityAndCalculationBasis")}</StatusMessage>}
    </section>
    <p className="text-xs text-muted">{t("recommendationresult.calculationTimeKorea") + " "}<time dateTime={result.calculatedAt} title={result.calculatedAt}>
      {localizedDateTimeFormat({ timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'medium' }).format(new Date(result.calculatedAt))}
    </time></p>
  </section>
}

function Metric({ label, value }) {
  return <div><dt>{label}</dt><dd>{value}</dd></div>
}
