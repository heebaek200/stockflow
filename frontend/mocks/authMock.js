import { createHash, randomUUID } from 'node:crypto'
import { MOCK_VERIFICATION_CODE, mockOwner, mockStaff } from './fixtures.js'
import { failure, success } from './responses.js'

const ownerPath = '/api/auth/owners'
const emailPath = `${ownerPath}/email-verifications`
const cookieName = 'stockflow_refresh'
const seconds = 1000

function normalizeEmail(email) {
  return typeof email === 'string' ? email.trim().toLowerCase() : ''
}

function digest(password) {
  return createHash('sha256').update(password).digest('hex')
}

function cookie(value, maxAge) {
  return `${cookieName}=${value}; Max-Age=${maxAge}; Path=/api/auth; HttpOnly; Secure; SameSite=Strict`
}

function validationFailure(field, code, message) {
  return failure('VALIDATION_FAILED', { errors: [{ field, code, message }] })
}

/** 개발용 목 서버 인스턴스마다 독립적인 인증 상태를 초기화한다. */
export function createAuthMock(now = Date.now) {
  const owners = new Map([[mockOwner.email, { hash: digest(mockOwner.password), account: { ...mockOwner.account } }]])
  const challenges = new Map()
  const latestChallenge = new Map()
  const proofs = new Map()
  const sessions = new Set()
  let nextAccountId = 3

  function sendVerification(body) {
    const email = normalizeEmail(body.email)
    if (email.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
      return validationFailure('email', 'INVALID_FORMAT', '올바른 이메일을 입력해 주세요.')
    }

    const previous = latestChallenge.get(email)
    const currentTime = now()
    if (previous && previous.sentAt + 60 * seconds > currentTime) {
      const remaining = Math.ceil((previous.sentAt + 60 * seconds - currentTime) / seconds)
      return failure('EMAIL_VERIFICATION_COOLDOWN', { headers: { 'Retry-After': String(remaining) } })
    }

    if (previous) challenges.delete(previous.id)
    const id = randomUUID()
    const challenge = { id, email, sentAt: currentTime, attempts: 5 }
    latestChallenge.set(email, challenge)
    challenges.set(id, challenge)
    return success({ verificationId: id }, 202)
  }

  function confirmVerification(id, body) {
    if (typeof body.code !== 'string' || !/^[0-9]{6}$/.test(body.code)) {
      return validationFailure('code', 'INVALID_FORMAT', '숫자 6자리를 입력해 주세요.')
    }

    const challenge = challenges.get(id)
    if (!challenge || challenge.sentAt + 300 * seconds <= now()) {
      challenges.delete(id)
      return failure('EMAIL_VERIFICATION_INVALID')
    }
    if (body.code !== MOCK_VERIFICATION_CODE) {
      challenge.attempts--
      if (challenge.attempts === 0) challenges.delete(id)
      return failure('EMAIL_VERIFICATION_INVALID')
    }

    challenges.delete(id)
    const verificationToken = randomUUID()
    proofs.set(verificationToken, { email: challenge.email, expiresAt: now() + 600 * seconds })
    return success({ verificationToken })
  }

  function signup(body) {
    const email = normalizeEmail(body.email)
    const proof = proofs.get(body.verificationToken)
    if (!proof || proof.email !== email || proof.expiresAt <= now()) {
      return failure('EMAIL_VERIFICATION_INVALID')
    }
    const displayName = typeof body.displayName === 'string' ? body.displayName.trim() : ''
    if (!displayName || displayName.length > 100) {
      return validationFailure('displayName', 'INVALID_VALUE', '점주 이름을 1~100자로 입력해 주세요.')
    }
    if (typeof body.password !== 'string' || [...body.password].length < 8 || Buffer.byteLength(body.password) > 72) {
      return validationFailure('password', 'OUT_OF_RANGE', '비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.')
    }
    if (owners.has(email)) return failure('OWNER_EMAIL_DUPLICATE')

    const accountId = nextAccountId++
    owners.set(email, { hash: digest(body.password), account: { ...mockOwner.account, accountId, displayName } })
    proofs.delete(body.verificationToken)
    return success({ accountId }, 201)
  }

  function issueToken(session) {
    // Unsigned development fixture: sid is used only for the same browser coordination as real JWTs.
    const accessToken = `e30.${Buffer.from(JSON.stringify({ sid: session.id, nonce: randomUUID() })).toString('base64url')}.mock`
    session.accessTokens.add(accessToken)
    session.refreshCookie = randomUUID()
    return success({ accessToken, expiresIn: 900 }, 200, {
      'Set-Cookie': cookie(session.refreshCookie, 604800),
      'Cache-Control': 'no-store',
    })
  }

  function startSession(account) {
    const session = { id: randomUUID(), account, accessTokens: new Set() }
    sessions.add(session)
    return session
  }

  function signIn(account) {
    return issueToken(startSession(account))
  }

  function cookieSession(headers) {
    const value = (headers.get('cookie') ?? '').split('; ')
      .find(part => part.startsWith(cookieName + '='))?.slice(cookieName.length + 1)
    return value && [...sessions].find(session => session.refreshCookie === value)
  }

  function accessSession(headers) {
    const authorization = headers.get('authorization')
    const value = authorization?.startsWith('Bearer ') ? authorization.slice(7) : ''
    return value && [...sessions].find(session => session.accessTokens.has(value))
  }

  function changeDisplayName(owner, body) {
    const displayName = typeof body.displayName === 'string' ? body.displayName.trim() : ''
    if (!displayName || [...displayName].length > 100) {
      return validationFailure('displayName', 'OUT_OF_RANGE', '닉네임은 1자 이상, 100자 이하여야 합니다.')
    }
    owner.account.displayName = displayName
    return success({ displayName })
  }

  function changePassword(owner, { currentPassword, newPassword }) {
    if (typeof currentPassword !== 'string' || !currentPassword.trim() || currentPassword.length > 72) {
      return validationFailure('currentPassword', 'INVALID_VALUE', '현재 비밀번호를 입력해 주세요.')
    }
    if (typeof newPassword !== 'string' || !newPassword.trim() || [...newPassword].length < 8
      || Buffer.byteLength(newPassword) > 72) {
      return validationFailure('newPassword', 'OUT_OF_RANGE', '비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.')
    }
    if (Buffer.byteLength(currentPassword) > 72 || owner.hash !== digest(currentPassword)) {
      return failure('CURRENT_PASSWORD_INVALID')
    }
    if (newPassword === currentPassword) {
      return validationFailure('newPassword', 'INVALID_VALUE', '현재 비밀번호와 다른 비밀번호를 입력해 주세요.')
    }
    owner.hash = digest(newPassword)
    for (const session of sessions) {
      if (session.account === owner.account) sessions.delete(session)
    }
    const replacement = startSession(owner.account)
    replacement.refreshCookie = randomUUID()
    return new Response(null, { status: 204, headers: { 'Set-Cookie': cookie(replacement.refreshCookie, 604800) } })
  }

  /** Spring Boot와 동일한 경로와 응답 형식으로 목 요청 한 건을 처리한다. */
  return function handleAuthRequest(method, path, body, headers = new Headers()) {
    if (method === 'POST' && path === emailPath) return sendVerification(body)
    const verification = path.match(/^\/api\/auth\/owners\/email-verifications\/([^/]+)\/confirm$/)
    if (method === 'POST' && verification) return confirmVerification(verification[1], body)
    if (method === 'POST' && path === `${ownerPath}/signup`) return signup(body)

    if (method === 'POST' && path === `${ownerPath}/login`) {
      const owner = owners.get(normalizeEmail(body.email))
      return owner && typeof body.password === 'string' && owner.hash === digest(body.password)
        ? signIn(owner.account) : failure('INVALID_CREDENTIALS')
    }
    if (method === 'POST' && path === '/api/auth/staff/login') {
      return body.loginId === mockStaff.loginId && body.password === mockStaff.password
        ? signIn(mockStaff.account) : failure('INVALID_CREDENTIALS')
    }
    if (method === 'GET' && path === '/api/auth/me') {
      const session = accessSession(headers)
      return session ? success(session.account) : failure('UNAUTHENTICATED')
    }
    if (method === 'PUT' && [`${ownerPath}/me/display-name`, `${ownerPath}/me/password`].includes(path)) {
      const session = accessSession(headers)
      if (!session) return failure('UNAUTHENTICATED')
      const owner = [...owners.values()].find(candidate => candidate.account === session.account)
      if (!owner) return failure('ACCESS_DENIED')
      return path.endsWith('/display-name') ? changeDisplayName(owner, body) : changePassword(owner, body)
    }
    if (method === 'POST' && path === `${ownerPath}/me/withdrawal`) {
      const session = accessSession(headers)
      if (!session) return failure('UNAUTHENTICATED')
      const owner = [...owners].find(([, candidate]) => candidate.account === session.account)
      if (!owner) return failure('ACCESS_DENIED')
      if (typeof body.currentPassword !== 'string' || !body.currentPassword.trim() || body.currentPassword.length > 72) {
        return validationFailure('currentPassword', 'INVALID_VALUE', '현재 비밀번호를 입력해 주세요.')
      }
      if (owner[1].hash !== digest(body.currentPassword)) return failure('CURRENT_PASSWORD_INVALID')
      if (session.account.entitlementActive) return failure('OWNER_WITHDRAWAL_ENTITLEMENT')
      if (session.account.ownerContext.activeStoreIds.length && body.confirmStores !== true) {
        return failure('OWNER_WITHDRAWAL_STORE_CONFIRMATION')
      }
      owners.delete(owner[0])
      for (const active of sessions) {
        if (active.account === session.account) sessions.delete(active)
      }
      return new Response(null, { status: 204, headers: { 'Set-Cookie': cookie('', 0) } })
    }
    if (method === 'POST' && path === '/api/auth/refresh') {
      const session = cookieSession(headers)
      return session ? issueToken(session) : failure('UNAUTHENTICATED')
    }
    if (method === 'POST' && path === '/api/auth/logout') {
      const session = accessSession(headers) || cookieSession(headers)
      if (!session) return failure('UNAUTHENTICATED')
      sessions.delete(session)
      return new Response(null, { status: 204, headers: { 'Set-Cookie': cookie('', 0) } })
    }
    return failure('RESOURCE_NOT_FOUND')
  }
}
