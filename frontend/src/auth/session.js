import { login, logout, refreshLogin } from '../api/authApi.js'

const metadataKey = 'stockflow.auth.state'
const lockName = 'stockflow.auth.cookie'
const channel = new BroadcastChannel(lockName)
let session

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
  // 탭 간 쿠키 변경을 순서대로 처리하고, 다른 탭에 유효한 토큰이 있으면 먼저 받아 사용한다.
  return navigator.locks.request(lockName, async () => {
    const cached = validSession() || await waitForPeer()
    if (cached && cached.accessToken !== rejectedToken) return cached
    return publish(await refreshLogin())
  })
}

/** 로그인 후 토큰을 저장하고 다른 탭과 로그인 상태를 동기화한다. */
export function signIn(role, credentials) {
  return navigator.locks.request(lockName, async () => publish(await login(role, credentials)))
}

/** 인증이 필요한 API에서 UNAUTHENTICATED를 받으면 토큰을 갱신해 한 번 재시도한다. */
export async function requestWithSession(call) {
  const active = validSession() || await refresh()
  try {
    return await call(active.accessToken)
  } catch (error) {
    if (error.code !== 'UNAUTHENTICATED') throw error
    const renewed = await refresh(active.accessToken)
    return call(renewed.accessToken)
  }
}

/** 로그인 상태를 무효화하고 같은 브라우저의 다른 탭에서도 메모리에 보관한 토큰을 지운다. */
export function signOut() {
  return navigator.locks.request(lockName, async () => {
    try {
      await logout(validSession()?.accessToken)
    } catch (error) {
      if (error.code !== 'UNAUTHENTICATED') throw error
    }
    const revision = crypto.randomUUID()
    localStorage.setItem(metadataKey, revision)
    session = undefined
    channel.postMessage({ kind: 'logout', revision })
  })
}
