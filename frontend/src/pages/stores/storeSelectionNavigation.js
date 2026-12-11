import { routes } from '../../app/routes.js'
import { onboardingSteps } from './onboardingSteps.js'

/** 점포별 서버 체크리스트를 확인해 선택 후 이동할 경로를 반환한다. */
export async function resolveStoreSelectionPath(storeId, loadChecklist) {
  const checklist = await loadChecklist(storeId)
  if (String(checklist?.storeId) !== String(storeId) || !Array.isArray(checklist.steps)) {
    throw new Error('점포 설정 진행 상태를 확인할 수 없습니다.')
  }

  const completedAtByCode = new Map(checklist.steps.map(step => [step.stepCode, step.completedAt]))
  const onboardingComplete = onboardingSteps.every(step => Boolean(completedAtByCode.get(step.code)))
  return routes.storeSelectionPath(storeId, { onboardingComplete })
}
