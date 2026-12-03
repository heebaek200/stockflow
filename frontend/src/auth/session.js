import { login, logout, refreshLogin } from '../api/authApi.js'
import { request } from '../api/http.js'
import { ApiError } from '../api/ApiError.js'

const metadataKey = 'stockflow.auth.state'
const lockName = 'stockflow.auth.cookie'
const channel = new BroadcastChannel(lockName)
const listeners = new Set()
let session, verification
let snapshot = { status: 'anonymous', generation: undefined }

function metadata() {
  try {
    const value = JSON.parse(localStorage.getItem(metadataKey))
    return value && typeof value.generation === 'string' && Number.isInteger(value.version)
      && ['ready', 'rotating', 'recoverable', 'ended'].includes(value.status) ? value : undefined
  } catch { return undefined }
}

function update(next) {
  snapshot = next
  listeners.forEach(listener => listener())
}

function synchronize() {
  const current = metadata()
  const same = current?.generation === snapshot.generation
  const uncertain = current?.uncertain || current?.status === 'recoverable'
  const error = current?.status === 'recoverable' ? recoveryRequired() : undefined
  if (!same || (current?.status === 'ended' && snapshot.status !== 'anonymous')
    || (uncertain && current.status !== 'ended'
      && (snapshot.status !== 'checking' || !!snapshot.error !== !!error || snapshot.recovery !== current.attempt))) {
    if (!same || current?.status === 'ended') session = undefined
    verification = undefined
    update({ generation: current?.generation, status: current && current.status !== 'ended' ? 'checking' : 'anonymous',
      account: same && current?.status !== 'ended' ? snapshot.account : undefined,
      recovery: uncertain ? current.attempt : undefined, error })
  }
  return current
}

function store(current) {
  if (current) localStorage.setItem(metadataKey, JSON.stringify(current))
  else localStorage.removeItem(metadataKey)
  synchronize()
  channel.postMessage({ kind: 'state' })
}

function changed() {
  return new ApiError(0, { code: 'SESSION_CHANGED', message: '로그인 계정이 변경되었습니다.' })
}

function unauthenticated(error) {
  return error.status === 401 && error.code === 'UNAUTHENTICATED'
}

function recoveryRequired() {
  return new ApiError(0, { code: 'AUTH_RECOVERY_REQUIRED', message: '인증 상태를 다시 확인해 주세요.' })
}

// This claim coordinates browser state only; the server still verifies the JWT and permissions.
function tokenSid(token) {
  try {
    const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
    const sid = JSON.parse(atob(payload)).sid
    if (typeof sid === 'string' && /^[a-f0-9-]{36}$/.test(sid)) return sid
  } catch {}
  throw recoveryRequired()
}

function requireGeneration(generation, allowUncertain = false) {
  const current = synchronize()
  if (!current || current.generation !== generation || current.status === 'ended'
    || (!allowUncertain && current.uncertain)) throw changed()
  return current
}

function validSession() {
  const current = metadata()
  return current?.status === 'ready' && session?.generation === current.generation
    && !current.uncertain && session.sid === current.sid
    && session.version === current.version && session.expiresAt > Date.now() ? session : undefined
}

function endLogin(generation) {
  const current = metadata()
  if (current?.generation !== generation) return
  store({ ...current, status: 'ended' })
}

// Verify identity once for each login, independently in every tab.
function verifyAccount(active) {
  if (snapshot.generation === active.generation && snapshot.status === 'authenticated') return Promise.resolve()
  if (verification?.generation === active.generation) return verification.promise
  const generation = active.generation
  const promise = Promise.resolve().then(async () => {
    for (let attempt = 0; attempt < 2; attempt++) {
      try {
        requireGeneration(generation)
        const account = await request('/api/auth/me', { accessToken: active.accessToken })
        requireGeneration(generation)
        update({ generation, status: 'authenticated', account })
        return
      } catch (error) {
        requireGeneration(generation)
        if (unauthenticated(error)) {
          // Under the cookie lock, reuse a newer version or confirm expiry via refresh.
          active = await refresh(generation, active.accessToken, active.version)
          requireGeneration(generation)
          if (attempt === 0) continue
        }
        update({ generation, status: 'checking', error })
        throw error
      }
    }
  })
  verification = { generation: active.generation, promise }
  return promise
}

function accept(active) {
  const current = synchronize()
  if (current?.status !== 'ready' || active?.generation !== current.generation
    || active.version !== current.version || active.expiresAt <= Date.now()) return
  try { if (tokenSid(active.accessToken) !== current.sid || active.sid !== current.sid) return } catch { return }
  session = active
  void verifyAccount(active).catch(() => {})
}

channel.addEventListener('message', ({ data }) => {
  if (!data) return
  synchronize()
  if (data.kind === 'request') {
    const active = validSession()
    if (active) channel.postMessage({ kind: 'token', session: active })
  }
  if (data.kind === 'token') accept(data.session)
})

window.addEventListener('storage', event => {
  if (event.key !== metadataKey && event.key !== null) return
  synchronize()
  channel.postMessage({ kind: 'request' })
})

function publish(data, previous) {
  const sid = tokenSid(data?.accessToken)
  const same = previous?.sid === sid
  const generation = same ? previous.generation : crypto.randomUUID()
  const version = same ? previous.version + 1 : 0
  store({ generation, version, sid, status: 'ready', attempt: previous?.attempt })
  session = { generation, version, sid, accessToken: data.accessToken, expiresAt: Date.now() + data.expiresIn * 1000 }
  channel.postMessage({ kind: 'token', session })
  return session
}

function waitForPeer(milliseconds) {
  return new Promise(resolve => {
    const finish = () => {
      clearTimeout(timer)
      channel.removeEventListener('message', listener)
      resolve(validSession())
    }
    const listener = ({ data }) => {
      if ((data?.kind === 'token' && validSession()) || metadata()?.status === 'ended') finish()
    }
    const timer = setTimeout(finish, milliseconds)
    channel.addEventListener('message', listener)
    channel.postMessage({ kind: 'request' })
  })
}

function refresh(generation, rejectedToken, observedVersion = metadata()?.version ?? -1) {
  const observedAttempt = metadata()?.attempt
  const observedStatus = metadata()?.status
  return navigator.locks.request(lockName, async () => {
    let current = synchronize()
    if (generation) requireGeneration(generation, true)
    if (current?.status === 'ended') throw new ApiError(401, { code: 'UNAUTHENTICATED' })
    // Requests already queued behind a failed attempt do not each launch another recovery.
    if (current?.status === 'recoverable'
      && (current.attempt !== observedAttempt || observedStatus === 'rotating')) throw recoveryRequired()
    let cached = validSession()
    if (cached && cached.accessToken !== rejectedToken) return cached

    // Wait for normal delivery first; if its owner disappeared, recover once with the current cookie.
    const advanced = current && (current.version > observedVersion || current.status === 'rotating')
    cached = await waitForPeer(advanced ? 3000 : 250)
    if (generation) requireGeneration(generation, true)
    current = synchronize()
    if (cached && cached.accessToken !== rejectedToken) return cached
    if (current?.status === 'ended') throw changed()
    current = current ?? { generation: crypto.randomUUID(), version: -1 }
    current = { ...current, attempt: crypto.randomUUID(),
      uncertain: !!(advanced || current.uncertain || current.status === 'recoverable') }
    store({ ...current, status: 'rotating' })
    try {
      const data = await refreshLogin()
      requireGeneration(current.generation, true)
      return publish(data, current)
    } catch (error) {
      if (unauthenticated(error)) endLogin(current.generation)
      else if (metadata()?.generation === current.generation) {
        store({ ...current, status: 'recoverable', uncertain: true })
      }
      throw error
    }
  })
}

/** Refreshes within the same login keep the same React snapshot. */
export const getSessionSnapshot = () => snapshot
export function subscribeSession(listener) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

/** Restore a cookie-backed login before mounting a protected screen. */
export async function restoreSession() {
  const current = synchronize()
  const active = validSession() || await refresh(current?.generation)
  if (snapshot.error) verification = undefined
  await verifyAccount(active)
}

/** A new login gets a new generation; rotation keeps the existing generation. */
export async function signIn(role, credentials) {
  const active = await navigator.locks.request(lockName, async () => {
    const previous = synchronize(), previousSnapshot = snapshot
    const pending = { ...(previous ?? { generation: crypto.randomUUID(), version: -1 }),
      attempt: crypto.randomUUID(), status: 'rotating', uncertain: true }
    // Persist uncertainty BEFORE the cookie-changing request, including when this tab later closes.
    store(pending)
    try { return publish(await login(role, credentials), pending) }
    catch (error) {
      if (error.status >= 400 && error.status < 500) {
        store(previous)
        update({ ...previousSnapshot, error })
      } else store({ ...pending, status: 'recoverable' })
      throw error
    }
  })
  await verifyAccount(active)
}

/** Bind a request and its single retry to one login, and discard late results. */
export async function requestWithSession(call) {
  synchronize()
  if (snapshot.status !== 'authenticated') throw changed()
  const generation = snapshot.generation
  const active = validSession() || await refresh(generation)
  requireGeneration(generation)
  await verifyAccount(active)
  requireGeneration(generation)
  try {
    const result = await call(active.accessToken)
    requireGeneration(generation)
    return result
  } catch (error) {
    requireGeneration(generation)
    if (!unauthenticated(error)) throw error
    const renewed = await refresh(generation, active.accessToken, active.version)
    requireGeneration(generation)
    await verifyAccount(renewed)
    requireGeneration(generation)
    try {
      const result = await call(renewed.accessToken)
      requireGeneration(generation)
      return result
    } catch (failure) {
      requireGeneration(generation)
      if (unauthenticated(failure)) {
        // A rejected retry is not evidence of expiry: it may already have been superseded.
        // Resolve it under the same lock as rotation/login without replaying the business call again.
        await refresh(generation, renewed.accessToken, renewed.version)
        requireGeneration(generation)
      }
      throw failure
    }
  }
}

/** Serialize logout with cookie rotation and clear authentication in every tab. */
export function signOut() {
  const generation = synchronize()?.generation
  return navigator.locks.request(lockName, async () => {
    if (generation) requireGeneration(generation)
    try {
      await logout(validSession()?.accessToken)
    } catch (error) {
      if (!unauthenticated(error)) throw error
    }
    endLogin(generation)
  })
}
