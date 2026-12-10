/** 설정 확인 완료 요청은 API 계약상 점주와 허용된 이용권 상태에 한한다. */
export function canConfirmOnboardingSettings(account) {
  return account?.role === 'OWNER'
    && ['NOT_PURCHASED', 'ACTIVE'].includes(account.ownerContext?.entitlementState)
}
