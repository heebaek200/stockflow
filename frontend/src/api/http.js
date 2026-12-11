import { ApiError } from './ApiError.js'

/** 동일 출처에 JSON을 요청하고 공통 API 응답의 데이터 필드를 꺼내 반환한다. */
export async function request(path, { method = 'GET', body, accessToken, headers = {}, parseJson } = {}) {
  let response
  try {
    response = await fetch(path, {
      method,
      headers: {
        ...headers,
        ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
        ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      credentials: 'same-origin',
    })
  } catch {
    throw new ApiError(0, { message: '서버에 연결할 수 없습니다.' })
  }

  if (response.status === 204) return undefined
  const envelope = await (parseJson ? response.text().then(parseJson) : response.json()).catch(() => null)
  if (!response.ok || !envelope) {
    throw new ApiError(response.status, envelope, Number(response.headers.get('Retry-After')))
  }
  return envelope.data
}
