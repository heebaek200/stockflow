import { routes } from '../../app/routes.js'
import { onboardingProgress } from './onboardingSteps.js'

/** 정보창과 점포 진입은 같은 필수 단계의 완료 여부를 확인한다. */
export function remainingOnboardingSteps(storeId, checklist) {
  if (String(checklist?.storeId) !== String(storeId) || !Array.isArray(checklist.steps)) {
    throw new Error('점포 설정 진행 상태를 확인할 수 없습니다.')
  }

  return onboardingProgress(checklist.steps).filter(step => !step.completedAt).length
}

/** 점포별 서버 체크리스트를 확인해 선택 후 이동할 경로를 반환한다. */
export async function resolveStoreSelectionPath(storeId, loadChecklist) {
  const checklist = await loadChecklist(storeId)
  const onboardingComplete = remainingOnboardingSteps(storeId, checklist) === 0
  return routes.storeSelectionPath(storeId, { onboardingComplete })
}

/** 점포별 서버 상태를 확인하고 선택 기록을 남긴 뒤, 유일한 진입 동작을 실행한다. */
export async function openStoreSelection(storeId, accountId, { loadChecklist, markSelected, navigate }) {
  const path = await resolveStoreSelectionPath(storeId, loadChecklist)
  markSelected(accountId, storeId)
  navigate(path)
  return path
}
