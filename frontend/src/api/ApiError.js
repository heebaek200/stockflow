/** API가 공개한 오류 메시지와 필드명으로 찾을 수 있는 입력 오류를 제공한다. */
import i18n, { t } from '../i18n/index.js'

export class ApiError extends Error {
  constructor(status, payload, retryAfter = 0) {
    super(payload?.message || t("apierror.requestCouldNotBeProcessed"))
    this.status = status
    this.code = payload?.code
    this.messageKey = typeof payload?.messageKey === 'string' && payload.messageKey.trim()
        ? payload.messageKey : undefined
    this.messageArgs = metadataArgs(payload?.messageArgs)
    const originalMessage = this.message
    Object.defineProperty(this, 'message', { configurable: true, get: () =>
      this.messageKey && i18n.exists(this.messageKey) ? t(this.messageKey, this.messageArgs) : originalMessage })
    // 기존 문자열 맵과 별도로 필드 코드·번역 메타데이터를 보존한다.
    this.errors = (Array.isArray(payload?.errors) ? payload.errors : [])
        .filter(error => error && typeof error.field === 'string' && typeof error.message === 'string')
        .map(error => ({
          field: error.field, code: error.code, message: error.message,
          messageKey: typeof error.messageKey === 'string' && error.messageKey.trim()
              ? error.messageKey : undefined,
          messageArgs: metadataArgs(error.messageArgs),
        }))
    this.fields = {}
    for (const error of this.errors) Object.defineProperty(this.fields, error.field, { enumerable: true, configurable: true,
      get: () => error.messageKey && i18n.exists(error.messageKey) ? t(error.messageKey, error.messageArgs) : error.message })
    this.traceId = typeof payload?.traceId === 'string' && payload.traceId.trim() ? payload.traceId : undefined
    this.retryAfter = retryAfter
  }
}

function metadataArgs(value) {
  return value && typeof value === 'object' && !Array.isArray(value) ? { ...value } : {}
}
