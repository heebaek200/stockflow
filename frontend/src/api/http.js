import { t } from '../i18n/index.js'
import { ApiError } from './ApiError.js'

/** 동일 출처에 JSON을 요청하고 공통 API 응답의 데이터 필드를 꺼내 반환한다. */
export async function request(path, { method = 'GET', body, accessToken, headers = {}, parseJson, signal } = {}) {
  let response
  try {
    response = await fetch(path, {
      method,
      headers: {
        ...headers,
        ...(body !== undefined ? {'Content-Type': 'application/json'} : {}),
        ...(accessToken ? {Authorization: `Bearer ${accessToken}`} : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      credentials: 'same-origin',
      ...(signal ? {signal} : {}),
    })
  } catch (error) {
    if (signal?.aborted || error?.name === 'AbortError') {
      throw new ApiError(0, {code: 'REQUEST_ABORTED', message: t("http.requestCanceled"), messageKey: "http.requestCanceled"})
    }
    throw new ApiError(0, {message: t("http.unableToConnectToTheServer"), messageKey: "http.unableToConnectToTheServer"})
  }

  if (response.status === 204) return undefined

  let text
  try {
    text = await response.text()
  } catch (error) {
    if (signal?.aborted || error?.name === 'AbortError') {
      throw new ApiError(0, {code: 'REQUEST_ABORTED', message: t("http.requestCanceled"), messageKey: "http.requestCanceled"})
    }
    throw invalidResponse(response)
  }
  if (!text.trim() && response.ok) return undefined

  const contentType = response.headers.get('Content-Type')?.split(';', 1)[0].trim().toLowerCase()
  const isJson = contentType === 'application/json' || contentType?.endsWith('+json')
  if (!isJson) {
    throw invalidResponse(response)
  }

  let envelope
  try {
    envelope = parseJson ? parseJson(text) : JSON.parse(text)
  } catch (error) {
    if (signal?.aborted || error?.name === 'AbortError') {
      throw new ApiError(0, {code: 'REQUEST_ABORTED', message: t("http.requestCanceled"), messageKey: "http.requestCanceled"})
    }
    throw invalidResponse(response)
  }

  if (!isApiResponse(envelope, response.ok)) {
    throw invalidResponse(response)
  }

  if (!response.ok) {
    throw new ApiError(
        response.status,
        envelope,
        Number(response.headers.get('Retry-After')),
    )
  }

  return envelope.data
}

function isApiResponse(envelope, isSuccess) {
  if (!envelope || typeof envelope !== 'object' || Array.isArray(envelope)) {
    return false
  }

  if (isSuccess) {
    // data: null은 유효하지만 data 속성 자체가 없는 응답은 잘못된 계약
    return Object.hasOwn(envelope, 'data')
  }

  if (
    typeof envelope.code !== 'string'
    || !envelope.code.trim()
    || typeof envelope.message !== 'string'
    || !envelope.message.trim()
  ) {
    return false
  }

  if (envelope.errors !== undefined) {
    if (!Array.isArray(envelope.errors)) return false

    return envelope.errors.every(error =>
      error
      && typeof error === 'object'
      && !Array.isArray(error)
      && typeof error.field === 'string'
      && typeof error.message === 'string',
    )
  }

  return true
}

function invalidResponse(response) {
  return new ApiError(response.status, {
    code: 'INVALID_RESPONSE',
    message: t("http.invalidServerResponsePleaseTryAgainLater"), messageKey: "http.invalidServerResponsePleaseTryAgainLater",
  }, Number(response.headers.get('Retry-After')))
}
