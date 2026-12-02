const metadataKey = 'stockflow.auth.state'
const lockName = 'stockflow.auth.cookie'
const channel = new BroadcastChannel(lockName)
let session

/** Carries safe API errors to shared form and authentication flows. */
export class ApiError extends Error {
  constructor(status, payload, retryAfter) {
    super(payload?.message || '요청을 처리하지 못했습니다.')
    this.status = status
    this.code = payload?.code
    this.fields = Object.fromEntries((payload?.errors || []).map(error => [error.field, error.message]))
    this.retryAfter = retryAfter
  }
}

function currentRevision() {
  return localStorage.getItem(metadataKey)
}

function validSession() {
  return session?.revision === currentRevision() && session?.expiresAt > Date.now() ? session : undefined
}

channel.addEventListener('message', ({ data }) => {
  if (data.kind === 'request') {
    const active = validSession()
    if (active) channel.postMessage({ kind: 'token', session: active })
    return
  }
  if (data.kind === 'token' && data.session.revision === currentRevision()) {
    session = data.session
  }
  if (data.kind === 'logout' && data.revision === currentRevision()) {
    session = undefined
  }
})

/** Sends a JSON API request using that request's declared authentication transport. */
export async function request(path, { method = 'GET', body, accessToken } = {}) {
  let response
  try {
    response = await fetch(path, {
      method,
      headers: {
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
  const envelope = await response.json().catch(() => null)
  if (!response.ok || !envelope) {
    throw new ApiError(response.status, envelope, Number(response.headers.get('Retry-After')))
  }
  return envelope.data
}

function publish(data) {
  const revision = crypto.randomUUID()
  localStorage.setItem(metadataKey, revision)
  session = { revision, accessToken: data.accessToken, expiresAt: Date.now() + data.expiresIn * 1000 }
  channel.postMessage({ kind: 'token', session })
  return session
}

function waitForPeer() {
  return new Promise(resolve => {
    const finish = () => {
      clearTimeout(timer)
      channel.removeEventListener('message', listener)
      resolve(validSession())
    }
    const listener = ({ data }) => {
      if (data.kind === 'token' && data.session.revision === currentRevision()) finish()
    }
    const timer = setTimeout(finish, 250)
    channel.addEventListener('message', listener)
    channel.postMessage({ kind: 'request' })
  })
}

function refresh(rejectedToken) {
  return navigator.locks.request(lockName, async () => {
    const cached = validSession() || await waitForPeer()
    if (cached && cached.accessToken !== rejectedToken) return cached
    return publish(await request('/api/auth/refresh', { method: 'POST' }))
  })
}

/** Serializes all cookie-writing login and refresh requests across browser tabs. */
export function signIn(role, body) {
  return navigator.locks.request(lockName, async () =>
    publish(await request(`/api/auth/${role}/login`, { method: 'POST', body })),
  )
}

/** Reads current account information and retries only once after an expired access token. */
export async function currentAccount() {
  const active = validSession() || await refresh()
  try {
    return await request('/api/auth/me', active)
  } catch (error) {
    if (error.code !== 'UNAUTHENTICATED') throw error
    return request('/api/auth/me', await refresh(active.accessToken))
  }
}

/** Revokes the active login and clears tokens in every tab that shares the cookie. */
export function signOut() {
  return navigator.locks.request(lockName, async () => {
    try {
      await request('/api/auth/logout', { method: 'POST', accessToken: validSession()?.accessToken })
    } catch (error) {
      if (error.code !== 'UNAUTHENTICATED') throw error
    }
    const revision = crypto.randomUUID()
    localStorage.setItem(metadataKey, revision)
    session = undefined
    channel.postMessage({ kind: 'logout', revision })
  })
}
