
export function assignmentFailure(error) {
  let message = error.message || '요청을 처리하지 못했습니다. 다시 시도해 주세요.'
  if (error.code === 'ENTITLEMENT_REQUIRED') message = '이용권이 만료되었거나 유효하지 않습니다. 이용권을 확인해 주세요.'
  else if (error.status === 403) message = '점원 배정과 권한을 변경할 권한이 없습니다.'
  else if (error.status === 409) message = '다른 변경과 충돌했습니다. 최신 목록을 확인한 뒤 다시 시도해 주세요.'
  return Object.assign(new Error(message), { traceId: error.traceId })
}

/** 변경 결과와 서버 상태 확인 결과를 분리한다. 거절된 요청도 최신 상태를 확인한다. */
export async function changeAssignment(save, refresh) {
  let saved = false, error, refreshError
  try { await save(); saved = true }
  catch (failure) { error = assignmentFailure(failure) }
  try { await refresh() }
  catch (failure) {
    const message = saved
      ? '변경은 저장되었지만 목록을 새로 불러오지 못했습니다. 목록을 다시 확인해 주세요.'
      : '최신 상태를 확인하지 못했습니다. 목록을 다시 불러온 뒤 작업해 주세요.'
    refreshError = Object.assign(new Error(message), { traceId: failure.traceId })
  }
  return { saved, error, refreshError }
}
