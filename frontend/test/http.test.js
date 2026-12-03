import assert from 'node:assert/strict'
import test from 'node:test'
import { ApiError } from '../src/api/ApiError.js'
import { request } from '../src/api/http.js'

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

test('accepts an empty logout response', async context => {
  context.mock.method(globalThis, 'fetch', async () => new Response(null, { status: 204 }))
  assert.equal(await request('/api/example'), undefined)
})
