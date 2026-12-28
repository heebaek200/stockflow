import { t } from '../i18n/index.js'
/** 저장 API의 공개 오류 코드에 맞춰 편집이 중단된 이유를 안내한다. */
export function writeAccessMessage(error) {
  if (error?.code === 'ENTITLEMENT_REQUIRED') return t("writeaccess.checkYourSubscriptionChangesCannotCurrentlyBeSaved")
  if (error?.code === 'ACCESS_DENIED') return t("writeaccess.youDoNotHavePermissionToMakeChanges")
  return ''
}
