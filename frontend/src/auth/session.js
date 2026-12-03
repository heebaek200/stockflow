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
      && ['ready', 'rotating', 'ended'].includes(value.status) ? value : undefined
  } catch { return undefined }
}

function update(next) {
  snapshot = next
  listeners.forEach(listener => listener())
}

function synchronize() {
  const current = metadata()
  if (current?.generation !== snapshot.generation
    || (current?.status === 'ended' && snapshot.status !== 'anonymous')) {
    session = undefined
    verification = undefined
    update({ generation: current?.generation, status: current && current.status !== 'ended' ? 'checking' : 'anonymous' })
  }
  return current
}

function store(current) {
  localStorage.setItem(metadataKey, JSON.stringify(current))
  synchronize()
  channel.postMessage({ kind: 'state' })
}

function changed() {
  return new ApiError(0, { code: 'SESSION_CHANGED', message: '로그인 계정이 변경되었습니다.' })
}

function unauthenticated(error) {
  return error.status === 401 && error.code === 'UNAUTHENTICATED'
}

function requireGeneration(generation) {
  const current = synchronize()
  if (!current || current.generation !== generation || current.status === 'ended') throw changed()
  return current
}

function validSession() {
  const current = metadata()
  return current?.status === 'ready' && session?.generation === current.generation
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
  const promise = Promise.resolve().then(async () => {
    try {
      requireGeneration(active.generation)
      const account = await request('/api/auth/me', { accessToken: active.accessToken })
      requireGeneration(active.generation)
      update({ generation: active.generation, status: 'authenticated', account })
    } catch (error) {
      requireGeneration(active.generation)
      if (unauthenticated(error)) endLogin(active.generation)
      else update({ generation: active.generation, status: 'checking', error })
      throw error
    }
  })
  verification = { generation: active.generation, promise }
  return promise
}

function accept(active) {
  const current = synchronize()
  if (current?.status !== 'ready' || active?.generation !== current.generation
    || active.version !== current.version || active.expiresAt <= Date.now()) return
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

function publish(data, generation, version) {
  store({ generation, version, status: 'ready' })
  session = { generation, version, accessToken: data.accessToken, expiresAt: Date.now() + data.expiresIn * 1000 }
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
  return navigator.locks.request(lockName, async () => {
    let current = synchronize()
    if (generation) requireGeneration(generation)
    if (current?.status === 'ended') throw new ApiError(401, { code: 'UNAUTHENTICATED' })
    let cached = validSession()
    if (cached && cached.accessToken !== rejectedToken) return cached

    // Never repeat a rotation merely because its channel message is late.
    const advanced = current && (current.version > observedVersion || current.status === 'rotating')
    cached = await waitForPeer(advanced ? 3000 : 250)
    if (generation) requireGeneration(generation)
    current = synchronize()
    if (cached && cached.accessToken !== rejectedToken) return cached
    if (current?.status === 'ended') throw changed()
    if (advanced) {
      endLogin(current.generation)
      throw new ApiError(401, { code: 'UNAUTHENTICATED' })
    }
    current = current ?? { generation: crypto.randomUUID(), version: -1 }
    store({ ...current, status: 'rotating' })
    try {
      const data = await refreshLogin()
      requireGeneration(current.generation)
      return publish(data, current.generation, current.version + 1)
    } catch (error) {
      endLogin(current.generation)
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
  const active = await navigator.locks.request(lockName, async () =>
    publish(await login(role, credentials), crypto.randomUUID(), 0))
  await verifyAccount(active)
}

/** Bind a request and its single retry to one login, and discard late results. */
export async function requestWithSession(call) {
  synchronize()
  if (snapshot.status !== 'authenticated') throw changed()
  const generation = snapshot.generation
  const active = validSession() || await refresh(generation)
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
    try {
      const result = await call(renewed.accessToken)
      requireGeneration(generation)
      return result
    } catch (failure) {
      requireGeneration(generation)
      if (unauthenticated(failure)) endLogin(generation)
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
