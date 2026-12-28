import { saveStoreDraft } from '../pages/stores/storeDraft.js'
import { completeSocialSignup, login, logout, refreshLogin } from '../api/authApi.js'
import { request } from '../api/http.js'
import { ApiError } from '../api/ApiError.js'
import { captureRequestScope } from './requestScope.js'

const metadataKey = 'stockflow.auth.state'
const lockName = 'stockflow.auth.cookie'
const channel = new BroadcastChannel(lockName)
const listeners = new Set()
const socialTabKey = 'stockflow.auth.social'
const tabStorage = globalThis.sessionStorage
let initialization, socialNotice, sessionNotice
let session, verification
let passwordChange
let snapshot = { status: 'anonymous', generation: undefined }

function metadata() {
  try {
    const value = JSON.parse(localStorage.getItem(metadataKey))
    return value && typeof value.generation === 'string' && Number.isInteger(value.version)
      && ['ready', 'rotating', 'recoverable', 'ended', 'social'].includes(value.status) ? value : undefined
  } catch { return undefined }
}

function update(next) {
  snapshot = { ...next, notice: passwordChangeNotice(next) ?? sessionNotice ?? socialNotice }
  listeners.forEach(listener => listener())
}

function passwordChangeNotice({ generation, status }) {
  if (!passwordChange || passwordChange.generation !== generation) return
  const { outcome, traceId } = passwordChange
  if (outcome === 'unknown') return { kind: 'uncertain', traceId, message: status === 'anonymous'
    ? '비밀번호 변경 여부를 확인하지 못했습니다. 새 비밀번호로 먼저 로그인을 시도해 주세요.'
    : '비밀번호 변경 여부를 확인하지 못했습니다.' }
  if (status === 'anonymous') return { kind: 'success', traceId,
    message: '비밀번호를 변경했습니다. 새 비밀번호로 다시 로그인해 주세요.' }
  if (status === 'authenticated') return { kind: 'success',
    message: '비밀번호를 변경했습니다. 다른 기기의 로그인이 종료되었습니다.' }
  return { kind: 'success', traceId, message: '비밀번호를 변경했습니다. 로그인 상태를 다시 확인해 주세요.' }
}

function synchronize(preserveSocialNotice = false, traceId) {
  const current = metadata()
  const same = current?.generation === snapshot.generation
  if (passwordChange?.generation !== current?.generation) passwordChange = undefined
  if (current?.status === 'ended') {
    saveStoreDraft(null)
    sessionNotice = current.endReason === 'expired' && snapshot.status !== 'anonymous'
        ? { kind: 'expired', message: '인증이 만료되었습니다. 다시 로그인해 주세요.', traceId }
        : undefined
  }
  if (!same && !preserveSocialNotice) socialNotice = undefined
  if (current?.status === 'social') {
    const social = { ...current.social, owned: tabStorage.getItem(socialTabKey) === current.social.id }
    if (snapshot.status !== 'social' || JSON.stringify(snapshot.social) !== JSON.stringify(social)) {
      session = verification = undefined
      update({ generation: current.generation, status: 'social', social,
        socialExpirationTraceId: social.phase === 'expired' ? traceId : undefined })
    }
    return current
  }
  const uncertain = current?.uncertain || current?.status === 'recoverable'
  const error = current?.status === 'recoverable' ? recoveryRequired(traceId) : undefined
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

function store(current, preserveSocialNotice = false, traceId) {
  if (current) localStorage.setItem(metadataKey, JSON.stringify(current))
  else localStorage.removeItem(metadataKey)
  synchronize(preserveSocialNotice, traceId)
  channel.postMessage({ kind: 'state' })
}

function changed() {
  return new ApiError(0, { code: 'SESSION_CHANGED', message: '로그인 계정이 변경되었습니다.' })
}

function unauthenticated(error) {
  return error.status === 401 && error.code === 'UNAUTHENTICATED'
}

function recoveryRequired(traceId) {
  return new ApiError(0, { code: 'AUTH_RECOVERY_REQUIRED', message: '인증 상태를 다시 확인해 주세요.', traceId })
}

function requireNoSocial(current = synchronize()) {
  if (current?.status === 'social') {
    throw new ApiError(0, { code: 'SOCIAL_AUTH_PENDING', message: '소셜 인증이 진행 중입니다. 완료하거나 로그인 상태를 복구해 주세요.' })
  }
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
  if (!current || current.generation !== generation || current.status === 'ended' || current.status === 'social'
    || (!allowUncertain && current.uncertain)) throw changed()
  return current
}

function validSession() {
  const current = metadata()
  return current?.status === 'ready' && session?.generation === current.generation
    && !current.uncertain && session.sid === current.sid
    && session.version === current.version && session.expiresAt > Date.now() ? session : undefined
}

function endLogin(generation, reason = null, traceId) {
  const current = metadata()
  if (current?.generation !== generation) return
  store({ ...current, status: 'ended', endReason: reason }, false, traceId)
}

/** 서버에서 비밀번호 변경을 확정한 로그인만 종료하며 다른 계정의 로그인은 보존한다. */
export function requireReauthentication(generation) {
  return navigator.locks.request(lockName, () => {
    const current = synchronize()
    if (!generation || current?.generation !== generation || current.status === 'social') return false
    endLogin(generation)
    return true
  })
}

/** 로그인 유형 전환 시 익명 화면의 오류만 지우며 인증·복구·소셜 상태는 유지한다. */
export function clearLoginError() {
  if (snapshot.status === 'anonymous' && snapshot.error) update({ ...snapshot, error: undefined })
}

/** 서버에 저장된 표시 이름을 같은 로그인에서 사용하는 공통 계정 정보에 반영한다. */
export function updateAccountDisplayName(generation, displayName) {
  requireGeneration(generation)
  if (snapshot.status !== 'authenticated') throw changed()
  update({ ...snapshot, account: { ...snapshot.account, displayName } })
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
        sessionNotice = undefined
        if (socialNotice?.kind === 'uncertain') socialNotice = undefined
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

function publish(data, previous, preserveSocialNotice = false) {
  const sid = tokenSid(data?.accessToken)
  const same = previous?.sid === sid
  const generation = same ? previous.generation : crypto.randomUUID()
  const version = same ? previous.version + 1 : 0
  if (passwordChange && passwordChange.generation === previous?.generation) {
    passwordChange = { ...passwordChange, generation }
  }
  store({ generation, version, sid, status: 'ready', attempt: previous?.attempt }, preserveSocialNotice)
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

function refresh(generation, rejectedToken, observedVersion = metadata()?.version ?? -1, { endOnFailure = false } = {}) {
  const observedAttempt = metadata()?.attempt
  const observedStatus = metadata()?.status
  return navigator.locks.request(lockName, async () => {
    let current = synchronize()
    requireNoSocial(current)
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
      if (passwordChange?.generation === current.generation && passwordChange.outcome === 'confirmed'
        && tokenSid(data?.accessToken) === passwordChange.previousSid) throw recoveryRequired()
      return publish(data, current)
    } catch (error) {
      if (unauthenticated(error) || endOnFailure) {
        endLogin(current.generation, generation ? 'expired' : null, error.traceId)
      }
      else if (metadata()?.generation === current.generation) {
        store({ ...current, status: 'recoverable', uncertain: true }, false, error.traceId)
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
  requireNoSocial(current)
  const active = validSession() || await refresh(current?.generation)
  if (snapshot.error) verification = undefined
  await verifyAccount(active)
}

export function lastLoginRole() {
  return localStorage.getItem('stockflow.auth.lastRole') === 'staff' ? 'staff' : 'owner'
}

/** A new login gets a new generation; rotation keeps the existing generation. */
export async function signIn(role, credentials) {
  const active = await navigator.locks.request(lockName, async () => {
    const previous = synchronize(), previousSnapshot = snapshot
    requireNoSocial(previous)
    socialNotice = undefined
    sessionNotice = undefined
    passwordChange = undefined
    const pending = { ...(previous ?? { generation: crypto.randomUUID(), version: -1 }),
      attempt: crypto.randomUUID(), status: 'rotating', uncertain: true }
    // Persist uncertainty BEFORE the cookie-changing request, including when this tab later closes.
    store(pending)
    try { return publish(await login(role, credentials), pending) }
    catch (error) {
      if (error.status >= 400 && error.status < 500) {
        store(previous)
        update({ ...previousSnapshot, error })
      } else store({ ...pending, status: 'recoverable' }, false, error.traceId)
      throw error
    }
  })
  await verifyAccount(active)
  localStorage.setItem('stockflow.auth.lastRole', role)
}

/** 새 비밀번호 변경을 제출하면 이전 요청의 안내를 지운다. */
export function clearOwnerPasswordNotice() {
  if (passwordChange) {
    passwordChange = undefined
    update(snapshot)
  }
}

/** 다른 탭의 로그인·갱신·로그아웃과 경합하지 않도록 새 쿠키를 같은 잠금 안에서 사용한다. */
export async function changeOwnerPassword(body) {
  const generation = synchronize()?.generation
  requireGeneration(generation)
  clearOwnerPasswordNotice()
  await restoreSession()
  const beforeChange = validSession()
  const result = await navigator.locks.request(lockName, async () => {
    const previous = requireGeneration(generation)
    const current = validSession() ?? beforeChange
    if (current?.generation !== generation) throw changed()
    const pending = { ...previous, attempt: crypto.randomUUID(), status: 'rotating' }
    store(pending)
    try {
      await request('/api/auth/owners/me/password', { method: 'PUT', accessToken: current.accessToken, body })
    } catch (error) {
      if (error.status >= 400 && error.status < 500) {
        store(previous)
        if (unauthenticated(error)) return { rejected: current, error }
      } else {
        passwordChange = { generation, outcome: 'unknown', traceId: error.traceId }
        store({ ...pending, status: 'recoverable', uncertain: true }, false, error.traceId)
      }
      throw error
    }

    passwordChange = { generation, outcome: 'confirmed', previousSid: previous.sid }
    try {
      const data = await refreshLogin()
      requireGeneration(generation)
      if (tokenSid(data?.accessToken) === previous.sid) throw recoveryRequired()
      return { active: publish(data, pending) }
    } catch (error) {
      if (unauthenticated(error)) endLogin(generation, 'expired', error.traceId)
      else if (metadata()?.generation === generation) {
        store({ ...pending, status: 'recoverable', uncertain: true }, false, error.traceId)
      }
      throw error
    }
  })
  if (result.rejected) {
    // 쿠키 잠금이 해제된 뒤 인증만 갱신한다. 비밀번호 변경 요청은 한 번만 보낸다.
    const { rejected, error } = result
    const renewed = await refresh(generation, rejected.accessToken, rejected.version, { endOnFailure: true })
    await verifyAccount(renewed)
    throw new ApiError(error.status, { code: error.code, traceId: error.traceId,
      message: '로그인 상태를 갱신했습니다. 비밀번호 변경을 다시 시도해 주세요.' })
  }
  await verifyAccount(result.active)
  requireGeneration(result.active.generation)
}

/** 최초 요청과 인증 갱신 후 재시도를 같은 로그인과 업무 화면에 한정한다. */
export async function requestWithSession(call, { signal } = {}) {
  if (signal?.aborted) throw requestAborted()
  synchronize()
  requireNoSocial()
  if (snapshot.status !== 'authenticated') throw changed()
  const generation = snapshot.generation
  const isCurrent = captureRequestScope()
  function requireCurrent() {
    requireGeneration(generation)
    if (!isCurrent()) throw requestAborted()
  }
  requireCurrent()
  const active = validSession() || await refresh(generation)
  if (signal?.aborted) throw requestAborted()
  requireGeneration(generation)
  await verifyAccount(active)
  requireCurrent()
  try {
    const result = await call(active.accessToken, signal)
    requireCurrent()
    return result
  } catch (error) {
    requireCurrent()
    if (signal?.aborted || error?.code === 'REQUEST_ABORTED') throw error
    if (!unauthenticated(error)) throw error
    const renewed = await refresh(generation, active.accessToken, active.version)
    if (signal?.aborted) throw requestAborted()
    requireGeneration(generation)
    await verifyAccount(renewed)
    requireCurrent()
    try {
      const result = await call(renewed.accessToken, signal)
      requireCurrent()
      return result
    } catch (failure) {
      requireCurrent()
      if (signal?.aborted || failure?.code === 'REQUEST_ABORTED') throw failure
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

function requestAborted() {
  return new ApiError(0, { code: 'REQUEST_ABORTED', message: '요청이 취소되었습니다.' })
}

/** Serialize logout with cookie rotation and clear authentication in every tab. */
export function signOut() {
  const generation = synchronize()?.generation
  return navigator.locks.request(lockName, async () => {
    requireNoSocial()
    if (generation) requireGeneration(generation)
    try {
      await logout(validSession()?.accessToken)
    } catch (error) {
      if (!unauthenticated(error)) throw error
    }
    passwordChange = undefined
    endLogin(generation)
  })
}

/** 외부 화면으로 이동하기 전에 모든 탭의 이전 인증 세대와 업무 요청을 차단한다. */
export async function startSocial(provider) {
  if (!['google', 'naver'].includes(provider)) throw new ApiError(400, { code: 'INVALID_REQUEST', message: '지원하지 않는 소셜 제공자입니다.' })
  await navigator.locks.request(lockName, () => {
    requireNoSocial()
    const id = crypto.randomUUID()
    tabStorage.setItem(socialTabKey, id)
    socialNotice = undefined
    store({ generation: crypto.randomUUID(), version: -1, status: 'social', uncertain: true,
      social: { id, phase: 'authorizing', expiresAt: Date.now() + 10 * 60 * 1000 } })
    // 이동 이후에는 잠금 대신 공유 진행 상태가 로그인·갱신·업무 요청을 막는다.
    location.assign(`/api/auth/social/${provider}/start`)
  })
}

function requireSocial(id, { live = false, owned = false } = {}) {
  const current = synchronize()
  if (current?.status !== 'social' || current.social.id !== id) throw changed()
  if (live && current.social.expiresAt <= Date.now()) {
    throw new ApiError(0, { code: 'SOCIAL_AUTH_EXPIRED', message: '소셜 인증 시간이 만료되었습니다. 로그인 상태를 복구하거나 인증을 다시 시작해 주세요.' })
  }
  if (owned && tabStorage.getItem(socialTabKey) !== id) throw changed()
  return current
}

/** 반드시 쿠키를 조회한다. 이전 메모리 토큰이나 다른 탭의 토큰을 복구에 사용하지 않는다. */
async function recoverSocialCookie(current, expectLogin = false) {
  const id = current.social.id
  const pending = { ...current, social: { ...current.social, phase: 'recovering', operation: crypto.randomUUID() } }
  store(pending)
  try {
    const data = await refreshLogin()
    requireSocial(id)
    // 같은 소셜 흐름의 쿠키 복구가 새 세대를 발급해도 취소·실패 안내는 이어간다.
    return publish(data, pending, true)
  } catch (error) {
    requireSocial(id)
    if (unauthenticated(error)) {
      if (expectLogin) socialNotice = {
        kind: 'failed', message: '소셜 로그인 상태를 확인할 수 없습니다. Google 또는 네이버로 다시 시도해 주세요.', traceId: error.traceId,
      }
      store({ generation: current.generation, version: -1, status: 'ended' })
      return undefined
    }
    store({ ...pending, social: { ...pending.social, phase: 'recoverable' } })
    update({ ...snapshot, error })
    throw error
  }
}

/** 중단·만료 또는 취소·실패 뒤 기존 쿠키를 재확인한다. 다른 탭에서도 명시적으로 복구할 수 있다. */
export async function recoverSocial(id) {
  const active = await navigator.locks.request(lockName, async () => {
    const recovered = await recoverSocialCookie(requireSocial(id))
    if (!recovered && socialNotice?.kind === 'uncertain') {
      socialNotice = undefined
      update({ ...snapshot })
    }
    return recovered
  })
  if (active) await verifyAccount(active)
}

async function verifySocialLogin(active, completed) {
  if (!active) return

  await verifyAccount(active)

  if (completed && snapshot.generation === active.generation
    && snapshot.status === 'authenticated'
    && snapshot.account?.role === 'OWNER') {
    localStorage.setItem('stockflow.auth.lastRole', 'owner')
  }
}

/** 가입 완료 응답이 불확실하면 POST를 반복하지 않고 쿠키 복구를 먼저 시도한다. */
export async function completeSocial(id, proof) {
  let completed = false
  const active = await navigator.locks.request(lockName, async () => {
    const current = requireSocial(id, { live: true, owned: true })
    if (current.social.phase !== 'email') throw changed()
    const pending = { ...current, social: { ...current.social, phase: 'completing' } }
    store(pending)
    try {
      const data = await completeSocialSignup(proof)
      requireSocial(id)
      const session = publish(data, pending)
      completed = true
      return session
    } catch (error) {
      requireSocial(id)
      if (!error.status || error.status >= 500 || error.status < 400) {
        socialNotice = { kind: 'uncertain', traceId: error.traceId,
          message: '가입 완료 응답을 확인하지 못해 로그인 상태를 확인했습니다. 로그인되지 않았다면 소셜 인증을 다시 시작해 주세요.' }
        return recoverSocialCookie(pending)
      }
      const phase = error.status === 401 ? 'expired' : 'email'
      store({ ...current, social: { ...current.social, phase } }, false, error.traceId)
      throw error
    }
  })
  await verifySocialLogin(active, completed)
}

/** React 화면을 띄우기 전에 반환 쿼리를 한 번 소비하고 새로고침의 공유 진행 상태를 복원한다. */
export function initializeSocialAuth() {
  if (initialization) return initialization
  const current = synchronize()
  const params = new URLSearchParams(location.search)
  if (!params.has('social')) {
    if (current?.status === 'social' && ['completing', 'recovering'].includes(current.social.phase)) {
      initialization = recoverSocial(current.social.id)
      return initialization
    }
    return Promise.resolve()
  }
  const values = params.getAll('social')
  const result = values.length === 1 ? values[0] : undefined
  params.delete('social')
  const query = params.toString()
  history.replaceState(null, '', `${location.pathname}${query ? `?${query}` : ''}${location.hash}`)
  initialization = navigator.locks.request(lockName, async () => {
    const latest = synchronize()
    if (location.pathname !== '/login' || latest?.status !== 'social'
      || current?.social?.id !== latest.social.id || tabStorage.getItem(socialTabKey) !== latest.social.id) {
      socialNotice = { kind: 'failed', message: '현재 소셜 인증의 반환 결과를 확인할 수 없습니다. 다시 시작해 주세요.' }
      update({ ...snapshot })
      return
    }
    if (latest.social.expiresAt <= Date.now()) return
    if (result === 'email_required' && latest.social.phase === 'authorizing') {
      store({ ...latest, social: { ...latest.social, phase: 'email', expiresAt: Date.now() + 20 * 60 * 1000 } })
      return
    }
    if (latest.social.phase !== 'authorizing') return
    const kind = ['success', 'cancelled', 'failed'].includes(result) ? result : 'failed'
    socialNotice = kind === 'success' ? undefined : { kind, message: kind === 'cancelled'
      ? '소셜 인증을 취소했습니다. 기존 로그인 상태를 다시 확인했습니다.'
      : '소셜 인증에 실패했습니다. Google 또는 네이버로 다시 시도해 주세요.' }
    return recoverSocialCookie(latest, kind === 'success')
  }).then(active => verifySocialLogin(active, result === 'success'))
  return initialization
}
