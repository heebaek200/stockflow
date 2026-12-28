import { catalog, fixed } from '../../i18n/catalog.js'
/** 서버 체크리스트 코드와 첫 설정 화면의 표시 정보를 연결한다. */
export const onboardingSteps = catalog([
  { code: 'STORE_REGISTRATION', title: fixed("staffcreateform.registerStore"), description: fixed("onboardingsteps.manageStoreAndSelectedAreaInformation"), href: storeId => `/stores/${storeId}/settings` },
  { code: 'ITEM_SETUP', title: fixed("onboardingsteps.registerItemsAndUnits"), description: fixed("onboardingsteps.prepareOperatingItemsAndBaseUnits"), href: storeId => `/stores/${storeId}/items` },
  { code: 'INITIAL_STOCK', title: fixed("itemstockpanel.enterOpeningStock"), description: fixed("onboardingsteps.enterCurrentStoreStockQuantities"), href: storeId => `/stores/${storeId}/items` },
  { code: 'REORDER_SETTINGS', title: fixed("onboardingsteps.orderSettings"), description: fixed("onboardingsteps.checkAndSaveEachItemSRecommendationRulesThen"), href: storeId => `/stores/${storeId}/settings#reorder-settings` },
  { code: 'ALERT_SETTINGS', title: fixed("onboardingsteps.setNotificationRules"), description: fixed("onboardingsteps.setItemThresholdsAndHeaderOrEmailNotificationTimes"), href: storeId => `/stores/${storeId}/settings#stock-alerts` },
])

/** 응답이 없거나 알 수 없는 단계는 완료로 간주하지 않는다. */
export function onboardingProgress(steps = []) {

  const completed = new Map(steps.map(step => [
      step.stepCode, step.completedAt
  ]))

  return onboardingSteps.map(step => ({
    ...step, completedAt: completed.get(step.code) ?? null
  }))
}
