import assert from 'node:assert/strict'
import test from 'node:test'
import { createAuthMock } from '../mocks/authMock.js'
import { MOCK_VERIFICATION_CODE, mockOwner, mockStaff } from '../mocks/fixtures.js'
import { readAuthHeaders } from '../mocks/mockApiPlugin.js'

const emailPath = '/api/auth/owners/email-verifications'

test('the Vite adapter forwards credentials without copying HTTP/2 pseudo-headers', () => {
  const headers = readAuthHeaders({
    ':authority': 'localhost:5173',
    ':method': 'POST',
    authorization: 'Bearer mock-token',
    cookie: 'stockflow_refresh=mock-cookie',
  })
  assert.deepEqual(Object.fromEntries(headers), {
    authorization: 'Bearer mock-token',
    cookie: 'stockflow_refresh=mock-cookie',
  })
})

test('signup uses one proof, and the created user can log in and view the account', async () => {
  const api = createAuthMock()
  const email = 'new.owner@example.test'
  const challenge = api('POST', emailPath, { email })
  assert.equal(challenge.status, 202)
  const { verificationId } = (await challenge.json()).data
  const confirmation = api('POST', `${emailPath}/${verificationId}/confirm`, { code: MOCK_VERIFICATION_CODE })
  const { verificationToken } = (await confirmation.json()).data
  const signup = { email, verificationToken, displayName: '새 카페 점주', password: mockOwner.password }

  assert.equal(api('POST', '/api/auth/owners/signup', signup).status, 201)
  assert.equal((await api('POST', '/api/auth/owners/signup', signup).json()).code, 'EMAIL_VERIFICATION_INVALID')

  const login = api('POST', '/api/auth/owners/login', { email, password: signup.password })
  const { accessToken } = (await login.json()).data
  const authorization = new Headers({ Authorization: `Bearer ${accessToken}` })
  const { data } = await api('GET', '/api/auth/me', {}, authorization).json()
  assert.equal(data.displayName, '새 카페 점주')
  assert.equal(data.role, 'OWNER')
})

test('resend cooldown, old-code invalidation, and the attempt limit match their documented behavior', async () => {
  let time = 0
  const api = createAuthMock(() => time)
  const email = 'cooldown@example.test'
  const first = (await api('POST', emailPath, { email }).json()).data.verificationId

  const early = api('POST', emailPath, { email })
  assert.equal(early.status, 429)
  assert.equal(early.headers.get('Retry-After'), '60')

  time = 60_000
  const second = (await api('POST', emailPath, { email }).json()).data.verificationId
  const submitCode = (id, code) => api('POST', `${emailPath}/${id}/confirm`, { code })
  assert.equal((await submitCode(first, MOCK_VERIFICATION_CODE).json()).code, 'EMAIL_VERIFICATION_INVALID')
  for (let attempt = 0; attempt < 5; attempt++) {
    assert.equal(submitCode(second, '000000').status, 400)
  }
  assert.equal((await submitCode(second, MOCK_VERIFICATION_CODE).json()).code, 'EMAIL_VERIFICATION_INVALID')
})

test('staff login uses the current cookie and logout revokes the mock session', async () => {
  const api = createAuthMock()
  const login = api('POST', '/api/auth/staff/login', { loginId: mockStaff.loginId, password: mockStaff.password })
  assert.match(login.headers.get('Set-Cookie'), /Max-Age=604800;/)
  const oldCookie = new Headers({ Cookie: login.headers.get('Set-Cookie').split(';')[0] })
  const refreshed = api('POST', '/api/auth/refresh', {}, oldCookie)
  assert.equal(refreshed.status, 200)
  assert.match(refreshed.headers.get('Set-Cookie'), /Max-Age=604800;/)
  assert.equal(api('POST', '/api/auth/refresh', {}, oldCookie).status, 401)
  const { accessToken } = (await refreshed.json()).data
  const authorization = new Headers({ Authorization: `Bearer ${accessToken}` })
  assert.equal((await api('GET', '/api/auth/me', {}, authorization).json()).data.role, 'STAFF')
  assert.equal(api('POST', '/api/auth/logout', {}, authorization).status, 204)
  assert.equal(api('GET', '/api/auth/me', {}, authorization).status, 401)
})

test('개발용 목 API는 저장된 닉네임과 새 비밀번호를 다음 로그인에도 적용한다', async () => {
  const api = createAuthMock()
  const login = password => api('POST', '/api/auth/owners/login', { email: mockOwner.email, password })
  const original = login(mockOwner.password)
  const originalCookie = new Headers({ Cookie: original.headers.get('Set-Cookie').split(';')[0] })
  const { accessToken } = (await original.json()).data
  const headers = new Headers({ Authorization: `Bearer ${accessToken}` })
  const newPassword = crypto.randomUUID()

  assert.equal(api('PUT', '/api/auth/owners/me/display-name', { displayName: '수정한 목 점주' }, headers).status, 200)
  const changed = api('PUT', '/api/auth/owners/me/password', { currentPassword: mockOwner.password, newPassword }, headers)
  assert.equal(changed.status, 204)
  assert.equal(await changed.text(), '')
  assert.equal(api('GET', '/api/auth/me', {}, headers).status, 401)
  assert.equal(api('POST', '/api/auth/refresh', {}, originalCookie).status, 401)
  const replacementCookie = new Headers({ Cookie: changed.headers.get('Set-Cookie').split(';')[0] })
  assert.equal(api('POST', '/api/auth/refresh', {}, replacementCookie).status, 200)
  assert.equal(login(mockOwner.password).status, 401)
  const next = (await login(newPassword).json()).data
  const account = await api('GET', '/api/auth/me', {}, new Headers({ Authorization: `Bearer ${next.accessToken}` })).json()
  assert.equal(account.data.displayName, '수정한 목 점주')
  assert.equal(account.data.ownerContext.canChangePassword, true)
})
