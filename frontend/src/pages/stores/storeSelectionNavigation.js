import { routes } from '../../app/routes.js'
import { onboardingProgress } from './onboardingSteps.js'

/** 정보창과 점포 진입은 같은 필수 단계의 완료 여부를 확인한다. */
export function remainingOnboardingSteps(storeId, checklist) {
  if (String(checklist?.storeId) !== String(storeId) || !Array.isArray(checklist.steps)) {
    throw new Error('점포 설정 진행 상태를 확인할 수 없습니다.')
  }

  return onboardingProgress(checklist.steps).filter(step => !step.completedAt).length
}

/** 계정의 첫 설정이 미완료일 때 점포별 서버 체크리스트를 확인한다. */
export async function resolveStoreSelectionPath(storeId, loadChecklist, onboardingComplete = false) {
  const complete = onboardingComplete || remainingOnboardingSteps(storeId, await loadChecklist(storeId)) === 0
  return routes.storeSelectionPath(storeId, { onboardingComplete: complete })
}

/** 진입 경로를 정한 뒤 점포 선택을 기록하고 이동한다. */
export async function openStoreSelection(storeId, accountId, { onboardingComplete, loadChecklist, markSelected, navigate }) {
  const path = await resolveStoreSelectionPath(storeId, loadChecklist, onboardingComplete)
  markSelected(accountId, storeId)
  navigate(path)
  return path
}
