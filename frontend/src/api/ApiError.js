/** API가 공개한 오류 메시지와 필드명으로 찾을 수 있는 입력 오류를 제공한다. */
export class ApiError extends Error {
  constructor(status, payload, retryAfter = 0) {
    super(payload?.message || '요청을 처리하지 못했습니다.')
    this.status = status
    this.code = payload?.code
    const fieldErrors = (Array.isArray(payload?.errors) ? payload.errors : []).filter(error =>
        error && typeof error.field === 'string' && typeof error.message === 'string',
    )
    this.fields = Object.fromEntries(fieldErrors.map(error => [error.field, error.message]))
    this.fieldCodes = Object.fromEntries(fieldErrors.map(error => [error.field, error.code]))
    this.traceId = typeof payload?.traceId === 'string' && payload.traceId.trim() ? payload.traceId : undefined
    this.retryAfter = retryAfter
  }
}
