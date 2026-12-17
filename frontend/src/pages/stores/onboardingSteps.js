/** 서버 체크리스트 코드와 첫 설정 화면의 표시 정보를 연결한다. */
export const onboardingSteps = [
  { code: 'STORE_REGISTRATION', title: '점포 등록', description: '점포 정보와 선택 상권 정보를 관리합니다.', href: storeId => `/stores/${storeId}/settings` },
  { code: 'ITEM_SETUP', title: '품목·단위 등록', description: '운영할 품목과 기준 단위를 준비합니다.', href: storeId => `/stores/${storeId}/items` },
  { code: 'INITIAL_STOCK', title: '초기 재고 입력', description: '현재 점포의 재고 수량을 입력합니다.', href: storeId => `/stores/${storeId}/items` },
  { code: 'REORDER_SETTINGS', title: '발주 설정', description: '품목별 추천 기준을 확인·저장한 뒤 첫 설정으로 돌아와 확인을 완료합니다.', href: storeId => `/stores/${storeId}/settings#reorder-settings` },
  { code: 'ALERT_SETTINGS', title: '알림 기준 설정', description: '품목별 기준과 헤더·이메일 알림 시각을 설정합니다.', href: storeId => `/stores/${storeId}/settings#stock-alerts` },
]

/** 응답이 없거나 알 수 없는 단계는 완료로 간주하지 않는다. */
export function onboardingProgress(steps = []) {

  const completed = new Map(steps.map(step => [
      step.stepCode, step.completedAt
  ]))

  return onboardingSteps.map(step => ({
    ...step, completedAt: completed.get(step.code) ?? null
  }))
}
