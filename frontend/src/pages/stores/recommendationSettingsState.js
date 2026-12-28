import { catalog, fixed } from '../../i18n/catalog.js'
/** 날짜 입력은 사용자 컴퓨터의 시간대와 무관하게 한국 업무일을 사용한다. */
export function koreaBusinessDate(now = new Date()) {
  return new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit', day: '2-digit' }).format(now)
}
export const canEditReorder = state => ['NOT_PURCHASED', 'ACTIVE'].includes(state)
export const canEditOperations = state => state === 'ACTIVE'
export const cafeTemplates = catalog([
  { name: fixed("recommendationsettingsstate.veryFreshAndFastMoving"), lookbackDays: 28, coverageDays: 3, safetyStockBasis: 'DAILY_CONSUMPTION_PERCENT', safetyStockRate: 0.25 },
  { name: fixed("recommendationsettingsstate.mediumTermStorage"), lookbackDays: 28, coverageDays: 7, safetyStockBasis: 'DAILY_CONSUMPTION_PERCENT', safetyStockRate: 0.4 },
  { name: fixed("recommendationsettingsstate.longTermStorageAndSupplies"), lookbackDays: 56, coverageDays: 14, safetyStockBasis: 'LEAD_TIME_CONSUMPTION_PERCENT', safetyStockRate: 0.75 },
])
export const defaultSeasons = catalog([
  { name: fixed("recommendationsettingsstate.spring"), startMonth: 3, startDay: 1, endMonth: 5, endDay: 31 },
  { name: fixed("recommendationsettingsstate.summer"), startMonth: 6, startDay: 1, endMonth: 8, endDay: 31 },
  { name: fixed("recommendationsettingsstate.autumn"), startMonth: 9, startDay: 1, endMonth: 11, endDay: 30 },
  { name: fixed("recommendationsettingsstate.winter"), startMonth: 12, startDay: 1, endMonth: 2, endDay: 29 },
])
/** 템플릿은 명세에 정의된 값만 바꾸며 평균 방식과 품목별 일수는 보존한다. */
export function applyCafeTemplate(fields, template) {
  const { name, ...values } = template
  return { ...fields, ...values, minimumOrderQuantity: '1', orderMultiple: '1' }
}
export function reorderBody(fields) {
  return { ...fields, lookbackDays: Number(fields.lookbackDays), coverageDays: Number(fields.coverageDays),
    leadTimeDays: fields.leadTimeDays === '' || fields.leadTimeDays == null ? null : Number(fields.leadTimeDays),
    shelfLifeDays: fields.shelfLifeDays === '' || fields.shelfLifeDays == null ? null : Number(fields.shelfLifeDays),
    safetyStockRate: Number(fields.safetyStockRate) }
}
