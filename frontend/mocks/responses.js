const publicErrors = {
  INVALID_REQUEST: [400, '요청 형식이 올바르지 않습니다.'],
  VALIDATION_FAILED: [400, '입력값을 확인해 주세요.'],
  EMAIL_VERIFICATION_INVALID: [400, '인증 코드 또는 이메일 확인 상태를 확인해 주세요.'],
  EMAIL_VERIFICATION_COOLDOWN: [429, '잠시 뒤 인증 코드를 다시 요청해 주세요.'],
  OWNER_EMAIL_DUPLICATE: [409, '이미 직접 가입한 이메일입니다.'],
  INVALID_CREDENTIALS: [401, '로그인 정보를 확인해 주세요.'],
  CURRENT_PASSWORD_INVALID: [400, '현재 비밀번호를 확인해 주세요.'],
  OWNER_WITHDRAWAL_ENTITLEMENT: [409, '만료되지 않은 이용권이 있어 탈퇴할 수 없습니다.'],
  OWNER_WITHDRAWAL_STORE_CONFIRMATION: [409, '운영 중인 점포가 남아 있습니다. 그래도 계정을 삭제하시겠습니까?'],
  UNAUTHENTICATED: [401, '로그인이 필요합니다.'],
  ACCESS_DENIED: [403, '접근 권한이 없습니다.'],
  RESOURCE_NOT_FOUND: [404, '요청한 대상을 찾을 수 없습니다.'],
  INTERNAL_ERROR: [500, '요청을 처리하는 중 오류가 발생했습니다.'],
}

/** 실제 API와 동일한 공통 형식으로 목 API의 성공 응답을 반환한다. */
export function success(data, status = 200, headers) {
  return Response.json({ status, code: 'SUCCESS', message: '요청을 처리했습니다.', data, errors: [], traceId: 'mock' }, { status, headers })
}

/** API 계약과 동일한 필드로 목 API의 공개 오류 응답을 구성한다. */
export function failure(code, { errors = [], headers } = {}) {
  const [status, message] = publicErrors[code]
  return Response.json({ status, code, message, data: null, errors, traceId: 'mock' }, { status, headers })
}
