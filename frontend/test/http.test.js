import assert from 'node:assert/strict'
import test from 'node:test'
import { ApiError } from '../src/api/ApiError.js'
import { request } from '../src/api/http.js'
import { parseDashboardJson } from '../src/api/dashboardJson.js'

test('대시보드 전용 JSON 해석은 정수 원문과 공통 오류 계약을 유지한다', async context => {
  context.mock.method(globalThis, 'fetch', async () => new Response('{"data":{"revenue":9223372036854775807}}', { headers: { 'Content-Type': 'application/json' } }))
  assert.equal((await request('/api/stores/1/dashboard', { parseJson: parseDashboardJson })).revenue, '9223372036854775807')
  context.mock.method(globalThis, 'fetch', async () => new Response('{"code":"ACCESS_DENIED","message":"권한 없음"}', { status: 403, headers: { 'Content-Type': 'application/json' } }))
  await assert.rejects(request('/api/stores/1/dashboard', { parseJson: parseDashboardJson }), error => error.status === 403 && error.code === 'ACCESS_DENIED')
})

test('unwraps data and uses the declared authorization and JSON headers', async context => {
  const fetch = context.mock.method(globalThis, 'fetch', async () => Response.json({ data: { accountId: 9 } }))
  const result = await request('/api/example', { method: 'POST', body: { name: '카페' }, accessToken: 'test-token' })
  assert.deepEqual(result, { accountId: 9 })
  assert.deepEqual(fetch.mock.calls[0].arguments, [
    '/api/example',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer test-token' },
      body: '{"name":"카페"}',
      credentials: 'same-origin',
    },
  ])
})

test('maps field errors and retry interval without exposing response internals', async context => {
  context.mock.method(globalThis, 'fetch', async () => Response.json({
    code: 'EMAIL_VERIFICATION_COOLDOWN',
    message: '잠시 뒤 다시 시도해 주세요.',
    errors: [{ field: 'email', message: '이메일을 확인해 주세요.' }],
  }, { status: 429, headers: { 'Retry-After': '60' } }))

  await assert.rejects(request('/api/example'), error => {
    assert.ok(error instanceof ApiError)
    assert.equal(error.code, 'EMAIL_VERIFICATION_COOLDOWN')
    assert.equal(error.retryAfter, 60)
    assert.deepEqual(error.fields, { email: '이메일을 확인해 주세요.' })
    return true
  })
})

test('preserves the server traceId on ApiError for support requests', async context => {
  context.mock.method(globalThis, 'fetch', async () => Response.json({
    code: 'INTERNAL_ERROR',
    message: '요청을 처리하지 못했습니다.',
    traceId: 'trace-support-123',
  }, { status: 500 }))

  await assert.rejects(request('/api/example'), error => {
    assert.ok(error instanceof ApiError)
    assert.equal(error.status, 500)
    assert.equal(error.code, 'INTERNAL_ERROR')
    assert.equal(error.traceId, 'trace-support-123')
    return true
  })
})

test('accepts an empty logout response', async context => {
  context.mock.method(globalThis, 'fetch', async () => new Response(null, { status: 204 }))
  assert.equal(await request('/api/example'), undefined)
})

test('accepts an empty successful response with a status other than 204', async context => {
  context.mock.method(globalThis, 'fetch', async () => new Response(null, { status: 202 }))
  assert.equal(await request('/api/example'), undefined)
})

test('classifies HTML error responses without exposing their bodies', async context => {
  context.mock.method(globalThis, 'fetch', async () => new Response('<html>private server details</html>', {
    status: 500,
    headers: { 'Content-Type': 'text/html' },
  }))

  await assert.rejects(request('/api/example'), error => {
    assert.equal(error.status, 500)
    assert.equal(error.code, 'INVALID_RESPONSE')
    assert.equal(error.message, '서버 응답 형식이 올바르지 않습니다. 잠시 후 다시 시도해 주세요.')
    assert.doesNotMatch(error.message, /private server details/)
    return true
  })
})

test('classifies malformed successful JSON without exposing its body', async context => {
  context.mock.method(globalThis, 'fetch', async () => new Response('{broken secret', {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  }))

  await assert.rejects(request('/api/example'), error => {
    assert.equal(error.status, 200)
    assert.equal(error.code, 'INVALID_RESPONSE')
    assert.equal(error.message, '서버 응답 형식이 올바르지 않습니다. 잠시 후 다시 시도해 주세요.')
    assert.doesNotMatch(error.message, /broken secret/)
    return true
  })
})

test('rejects a successful response with an unexpected content type safely', async context => {
  context.mock.method(globalThis, 'fetch', async () => new Response('plain response', {
    headers: { 'Content-Type': 'text/plain' },
  }))
  await assert.rejects(request('/api/example'), error => error.code === 'INVALID_RESPONSE')
})

test('passes AbortSignal to fetch and reports cancellation separately from network errors', async context => {
  const controller = new AbortController()
  const fetch = context.mock.method(globalThis, 'fetch', async (_path, options) => {
    assert.equal(options.signal, controller.signal)
    controller.abort()
    throw new DOMException('aborted', 'AbortError')
  })

  await assert.rejects(request('/api/example', { signal: controller.signal }), error => {
    assert.equal(error.code, 'REQUEST_ABORTED')
    assert.equal(error.message, '요청이 취소되었습니다.')
    return true
  })
  assert.equal(fetch.mock.calls.length, 1)

  context.mock.method(globalThis, 'fetch', async () => { throw new TypeError('network down') })
  await assert.rejects(request('/api/example'), error => {
    assert.equal(error.code, undefined)
    assert.equal(error.message, '서버에 연결할 수 없습니다. 연결을 확인한 뒤 다시 시도해 주세요.')
    return true
  })
})

test('HTTP 200의 최상위 배열 응답은 INVALID_RESPONSE로 처리한다', async context => {
  context.mock.method(globalThis, 'fetch', async () => new Response('[]', {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  }))

  await assert.rejects(request('/api/example'), error =>
      error.code === 'INVALID_RESPONSE',
  )
})

test('필드 오류가 계약과 다른 모양이면 INVALID_RESPONSE로 처리한다', async context => {
  context.mock.method(globalThis, 'fetch', async () => Response.json({
    code: 'VALIDATION_FAILED',
    message: '입력 오류',
    errors: { title: ['required'] },
  }, { status: 400 }))

  await assert.rejects(request('/api/example'), error =>
      error.code === 'INVALID_RESPONSE',
  )
})

test('공통 오류 형식이 아닌 서버 응답의 내부 메시지를 노출하지 않는다', async context => {
  context.mock.method(globalThis, 'fetch', async () => Response.json({
    status: 500,
    message: 'SAMPLE_INTERNAL_DIAGNOSTIC',
  }, { status: 500 }))

  await assert.rejects(request('/api/example'), error => {
    assert.equal(error.code, 'INVALID_RESPONSE')
    assert.doesNotMatch(error.message, /SAMPLE_INTERNAL_DIAGNOSTIC/)
    return true
  })
})

test('data가 null인 공통 성공 응답은 허용한다', async context => {
  context.mock.method(globalThis, 'fetch', async () => Response.json({
    data: null,
  }))

  assert.equal(await request('/api/example'), null)
})
