import { t } from '../../i18n/index.js'

export function assignmentFailure(error) {
  if (error.code === 'ENTITLEMENT_REQUIRED') return new Error(t("staffmanagement.theSubscriptionIsExpiredOrInvalidPleaseCheckIt"))
  if (error.status === 403) return new Error(t("staffmanagement.noPermissionToChangeStaffAssignmentsOrPermissions"))
  if (error.status === 409) return new Error(t("staffmanagement.conflictWithAnotherChangeCheckTheLatestListAnd"))
  return new Error(error.message || t("staffmanagement.unableToProcessTheRequestPleaseTryAgain"))
}

/** 변경 결과와 서버 상태 확인 결과를 분리한다. 거절된 요청도 최신 상태를 확인한다. */
export async function changeAssignment(save, refresh) {
  let saved = false, error, refreshError
  try { await save(); saved = true }
  catch (failure) { error = assignmentFailure(failure) }
  try { await refresh() }
  catch {
    refreshError = new Error(saved
      ? t("staffaccountactions.changesSavedButTheListCouldNotBeReloaded")
      : t("staffmanagement.unableToVerifyTheLatestStatusReloadTheList"))
  }
  return { saved, error, refreshError }
}
