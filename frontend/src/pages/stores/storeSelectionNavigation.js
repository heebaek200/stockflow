import { t } from '../../i18n/index.js'
import { routes } from '../../app/routes.js'
import { onboardingSteps } from './onboardingSteps.js'

/** 점포별 서버 체크리스트를 확인해 선택 후 이동할 경로를 반환한다. */
export async function resolveStoreSelectionPath(storeId, loadChecklist) {
  const checklist = await loadChecklist(storeId)
  if (String(checklist?.storeId) !== String(storeId) || !Array.isArray(checklist.steps)) {
    throw new Error(t("storeselectionnavigation.unableToVerifyStoreSetupProgress"))
  }

  const completedAtByCode = new Map(checklist.steps.map(step => [step.stepCode, step.completedAt]))
  const onboardingComplete = onboardingSteps.every(step => Boolean(completedAtByCode.get(step.code)))
  return routes.storeSelectionPath(storeId, { onboardingComplete })
}

/** 점포별 서버 상태를 확인하고 선택 기록을 남긴 뒤, 유일한 진입 동작을 실행한다. */
export async function openStoreSelection(storeId, accountId, { loadChecklist, markSelected, navigate }) {
  const path = await resolveStoreSelectionPath(storeId, loadChecklist)
  markSelected(accountId, storeId)
  navigate(path)
  return path
}
