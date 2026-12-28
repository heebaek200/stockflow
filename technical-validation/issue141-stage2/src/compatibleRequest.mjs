import { request } from '../../../frontend/src/api/http.js'

/** 기존 HTTP 모듈의 parseJson 확장 지점만 사용한다. 업무 소스는 수정하지 않는다. */
export async function compatibleRequest(path, options = {}) {
  let envelope
  try {
    return await request(path, { ...options, parseJson: text => { envelope = JSON.parse(text); return envelope } })
  } catch (error) {
    if (envelope && Array.isArray(envelope.errors)) {
      error.messageKey = envelope.messageKey
      error.messageArgs = envelope.messageArgs
      error.fieldErrors = envelope.errors
    }
    throw error
  }
}
