/** 로컬 목 서버에서 팀원이 함께 사용하는 테스트 계정과 확인 코드를 정의한다. */
export const MOCK_VERIFICATION_CODE = '123456'

export const mockOwner = {
  email: 'demo.owner@example.test',
  password: 'MockCafe!23',
  account: {
    accountId: 1,
    role: 'OWNER',
    displayName: '견본 카페 점주',
    entitlementActive: false,
    ownerContext: { onboardingComplete: false, activeStoreIds: [], entitlementState: 'NOT_PURCHASED', canChangePassword: true },
    staffContext: null,
  },
}

export const mockStaff = {
  loginId: 'demo-staff',
  password: 'MockCafe!23',
  account: {
    accountId: 2,
    role: 'STAFF',
    displayName: '견본 카페 점원',
    entitlementActive: true,
    ownerContext: null,
    staffContext: { storeId: 10, canViewDashboard: true, canCorrectReceipt: false },
  },
}
