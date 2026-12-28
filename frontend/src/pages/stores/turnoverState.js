import { catalog, fixed } from '../../i18n/catalog.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'

export const unavailableMessages = catalog({
  NO_CLOSING_STOCK_DATA: fixed("turnoverstate.noClosingStockDataIsAvailableToCalculateAn"),
  ZERO_AVERAGE_CLOSING_STOCK: fixed("turnoverstate.averageStockIsZeroSoTurnoverCannotBeCalculated"),
  DIVISION_BY_ZERO: fixed("turnoverstate.theCustomFormulaContainsDivisionByZero"),
})
export const templates = catalog({
  NET_SALES: fixed("turnoverstate.netSalesAverageClosingStock"),
  CONSUMPTION_ISSUES: fixed("turnoverstate.consumptionIssuesAverageClosingStock"),
  CUSTOM: fixed("turnoverstate.customInput"),
})
export function initialTurnoverRange(now = new Date()) {
  const today = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit', day: '2-digit' }).format(now)
  return { fromDate: `${today.slice(0, 7)}-01`, toDate: today }
}
/** 새 조건의 렌더부터 이전 결과를 숨기고 늦은 성공·실패를 모두 폐기한다. */
export function createTurnoverRequest(fetchData) {
  return createLatestRequest(fetchData, { isEmpty: data => data == null, initialStatus: 'loading' })
}
