import assert from 'node:assert/strict'
import test from 'node:test'
import { ApiError } from '../src/api/ApiError.js'
import { bindRequestScope } from '../src/auth/requestScope.js'

const deferred = () => {
  let resolve, reject
  const promise = new Promise((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}
const tick = () => new Promise(resolve => setImmediate(resolve))
const unauthenticated = () => new ApiError(401, { code: 'UNAUTHENTICATED' })
const errorResponse = (status, code, message = '요청을 처리할 수 없습니다.') => Response.json({
  status, code, message, data: null, errors: [], traceId: 'test',
}, { status })

test('마지막 로그인 유형은 로그아웃과 로그인 실패 후 유지되고 다음 성공 시 갱신된다', async context => {
  const env = await browser(context), tab = await env.tab()
  assert.equal(tab.lastLoginRole(), 'owner')
  await tab.signIn('staff', { loginId: 'staff01', password: 'password' })
  await tab.signOut()
  const next = await env.tab()
  assert.equal(next.lastLoginRole(), 'staff')
  const failure = context.mock.method(globalThis, 'fetch', async () => errorResponse(401, 'INVALID_CREDENTIALS'))
  await assert.rejects(env.login(next, 'wrong'))
  failure.mock.restore()
  next.clearLoginError()
  assert.equal(next.lastLoginRole(), 'staff')
  await env.login(next, 'owner@example.test')
  assert.equal(localStorage.getItem('stockflow.auth.lastRole'), 'owner')
})

test('페이지를 10회 연속 다시 열어도 유효한 갱신 응답이면 같은 로그인 세대를 유지한다', async context => {
  const env = await browser(context)
  let tab = await env.tab()
  await env.login(tab, 'owner@example.test')
  const generation = tab.getSessionSnapshot().generation
  for (let i = 0; i < 10; i++) {
    env.close(tab)
    tab = await env.tab(tab)
    await tab.restoreSession()
    const current = tab.getSessionSnapshot()
    assert.equal(current.status, 'authenticated')
    assert.equal(current.generation, generation)
    assert.equal(current.account.displayName, 'owner@example.test')
  }
  assert.equal(env.refreshes, 10)
})

test('로그인 탭 전환은 익명 로그인 오류만 지우고 세대와 인증 상태는 유지한다', async context => {
  const env = await browser(context), tab = await env.tab()
  context.mock.method(globalThis, 'fetch', async () => errorResponse(401, 'INVALID_CREDENTIALS', '로그인 실패'))
  await assert.rejects(env.login(tab, 'wrong'))
  assert.equal(tab.getSessionSnapshot().error.code, 'INVALID_CREDENTIALS')
  const before = tab.getSessionSnapshot()
  tab.clearLoginError()
  assert.equal(tab.getSessionSnapshot().error, undefined)
  assert.equal(tab.getSessionSnapshot().status, before.status)
  assert.equal(tab.getSessionSnapshot().generation, before.generation)
})

test('로그인 오류 제거로 인증 복구가 필요한 상태나 소셜 인증 상태를 해제하지 않는다', async context => {
  const env = await browser(context), tab = await env.tab()
  env.failLoginAfterCookie()
  await assert.rejects(env.login(tab, 'A'))
  const recovery = tab.getSessionSnapshot()
  assert.equal(recovery.status, 'checking')
  tab.clearLoginError()
  assert.strictEqual(tab.getSessionSnapshot(), recovery)
  await tab.restoreSession()
  await tab.startSocial('google')
  const social = tab.getSessionSnapshot()
  assert.equal(social.status, 'social')
  tab.clearLoginError()
  assert.strictEqual(tab.getSessionSnapshot(), social)
})

test('비밀번호 변경 성공의 로그인 종료는 모든 탭에 반영되고 새 계정 로그인은 보존한다', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  await tick()
  const old = a.getSessionSnapshot().generation
  await a.requireReauthentication(old)
  await tick()
  assert.equal(a.getSessionSnapshot().status, 'anonymous')
  assert.equal(b.getSessionSnapshot().status, 'anonymous')
  await assert.rejects(b.requestWithSession(async () => '허용되면 안 됨'))
  await env.login(b, 'B')
  await tick()
  await a.requireReauthentication(old)
  await tick()
  assert.equal(b.getSessionSnapshot().status, 'authenticated')
  assert.equal(b.getSessionSnapshot().account.accountId, 'B')
})
const tokenAccount = token => JSON.parse(Buffer.from(token.split('.')[1], 'base64url')).sub

test('인증 갱신 중 점포가 바뀌면 이전 업무 요청을 재전송하지 않는다', async context => {
  const env = await browser(context), tab = await env.tab()
  await env.login(tab, 'A')
  const original = globalThis.fetch
  let current = true, attempts = 0
  context.after(bindRequestScope(() => current))
  context.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path.endsWith('/refresh')) current = false
    return original(path, options)
  })
  await assert.rejects(tab.requestWithSession(async () => {
    attempts++
    throw unauthenticated()
  }), { code: 'REQUEST_ABORTED' })
  assert.equal(env.refreshes, 1)
  assert.equal(attempts, 1)
  assert.equal(tab.getSessionSnapshot().status, 'authenticated')
})

test('점포를 다시 열어도 이전 화면의 지연 응답을 폐기하고 새 요청만 허용한다', async context => {
  const env = await browser(context), tab = await env.tab()
  await env.login(tab, 'A')
  const leave = bindRequestScope(() => true)
  context.after(leave)
  const late = deferred()
  const pending = tab.requestWithSession(() => late.promise)
  await tick()
  leave()
  context.after(bindRequestScope(() => true))
  late.resolve('이전 응답')
  await assert.rejects(pending, { code: 'REQUEST_ABORTED' })
  assert.equal(await tab.requestWithSession(async () => '새 응답'), '새 응답')
})

test('비밀번호 변경 후 로그인 종료는 기존 공통 잠금이 해제될 때까지 공유 상태를 변경하지 않는다', async context => {
  const env = await browser(context), a = await env.tab()
  await env.login(a, 'A')
  const generation = env.metadata().generation, entered = deferred(), release = deferred()
  const held = navigator.locks.request('stockflow.auth.cookie', async () => { entered.resolve(); await release.promise })
  await entered.promise
  const ending = a.requireReauthentication(generation)
  await tick()
  const whileLocked = env.metadata().status
  release.resolve()
  await held
  await ending
  assert.equal(whileLocked, 'ready')
  assert.equal(env.metadata().status, 'ended')
})

test('다른 탭의 신규 로그인과 경합한 이전 세대 종료는 새 로그인을 보존한다', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  const generation = env.metadata().generation, entered = deferred(), release = deferred(), original = globalThis.fetch
  context.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path.endsWith('/login')) { entered.resolve(); await release.promise }
    return original(path, options)
  })
  const signingIn = env.login(b, 'B')
  await entered.promise
  const ending = a.requireReauthentication(generation)
  await tick()
  const whileLocked = env.metadata().status
  release.resolve()
  await signingIn
  const ended = await ending
  await tick()
  assert.equal(whileLocked, 'rotating')
  assert.equal(ended, false)
  assert.notEqual(env.metadata().generation, generation)
  assert.equal(env.metadata().status, 'ready')
  assert.equal(b.getSessionSnapshot().account.accountId, 'B')
})

test('토큰 갱신과 경합한 비밀번호 변경 종료는 최신 회전 버전을 종료하고 세션을 되살리지 않는다', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  const generation = env.metadata().generation, entered = deferred(), release = deferred(), original = globalThis.fetch
  context.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path.endsWith('/refresh')) { entered.resolve(); await release.promise }
    return original(path, options)
  })
  let attempts = 0
  const business = a.requestWithSession(async () => { if (!attempts++) throw unauthenticated(); return '응답' }).catch(error => error.code)
  await entered.promise
  const ending = b.requireReauthentication(generation)
  await tick()
  const whileLocked = env.metadata().status
  release.resolve()
  await business
  await ending
  assert.equal(whileLocked, 'rotating')
  assert.equal(env.metadata().generation, generation)
  assert.equal(env.metadata().version, 1)
  assert.equal(env.metadata().status, 'ended')
})

test('새 로그인 세대의 갱신 도중 이전 세대 종료 요청은 새 토큰과 계정을 보존한다', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  const oldGeneration = env.metadata().generation
  await env.login(b, 'B')
  const generation = env.metadata().generation, entered = deferred(), release = deferred(), original = globalThis.fetch
  context.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path.endsWith('/refresh')) { entered.resolve(); await release.promise }
    return original(path, options)
  })
  let attempts = 0
  const business = b.requestWithSession(async () => { if (!attempts++) throw unauthenticated(); return '새 계정 응답' })
  await entered.promise
  const ending = a.requireReauthentication(oldGeneration)
  await tick()
  const whileLocked = env.metadata().status
  release.resolve()
  assert.equal(await business, '새 계정 응답')
  assert.equal(await ending, false)
  assert.equal(whileLocked, 'rotating')
  assert.equal(env.metadata().generation, generation)
  assert.equal(env.metadata().version, 1)
  assert.equal(env.metadata().status, 'ready')
  assert.equal(b.getSessionSnapshot().account.accountId, 'B')
})

// Independent module instances represent tabs; only storage, locks, cookie and channel are shared.
async function browser(context) {
  const channels = []
  const storage = new Map()
  const lockQueues = new Map()
  let account = 'A', serverSid = crypto.randomUUID(), tokenNumber = 0, refreshes = 0, delayTokens = false, firstToken
  let role = 'OWNER'
  let brokenLogin = false, refreshFailure
  const tabs = new Map()
  const held = []
  const accounts = new Map()
  const requests = []
  let cookieValid = true, brokenComplete = false, completeFailure
  context.mock.method(globalThis, 'fetch', async (path, options) => {
    requests.push({ path, body: options.body && JSON.parse(options.body) })
    if (path === '/api/auth/social/complete') {
      if (completeFailure) return errorResponse(completeFailure.status, completeFailure.code)
      account = '소셜 점주'
      role = 'OWNER'
      serverSid = crypto.randomUUID()
      cookieValid = true
      if (brokenComplete) { brokenComplete = false; throw new TypeError('응답 유실') }
      const accessToken = `e30.${Buffer.from(JSON.stringify({ sid: serverSid, sub: account })).toString('base64url')}.test`
      accounts.set(accessToken, { accountId: account, displayName: account, role })
      return Response.json({ data: { accessToken, expiresIn: 900 } }, { status: 201 })
    }
    if (path.endsWith('/login') || path.endsWith('/refresh')) {
      if (path.endsWith('/login')) {
        const credentials = JSON.parse(options.body)
        account = credentials.email ?? credentials.loginId
        role = path.endsWith('/staff/login') ? 'STAFF' : 'OWNER'
        serverSid = crypto.randomUUID()
      } else {
        refreshes++
        if (!cookieValid) return errorResponse(401, 'UNAUTHENTICATED')
        if (refreshFailure) {
          const failure = refreshFailure
          refreshFailure = undefined
          if (failure === 'network') throw new TypeError('connection lost')
          return errorResponse(500, 'INTERNAL_ERROR')
        }
      }
      const accessToken = `e30.${Buffer.from(JSON.stringify({ sid: serverSid, sub: account, nonce: ++tokenNumber })).toString('base64url')}.test`
      accounts.set(accessToken, { accountId: account, displayName: account, role })
      if (path.endsWith('/login') && brokenLogin) {
        brokenLogin = false
        return new Response('truncated response', { status: 200 })
      }
      return Response.json({ data: { accessToken, expiresIn: 900 } })
    }
    if (path.endsWith('/logout')) return new Response(null, { status: 204 })
    return Response.json({ data: accounts.get(options.headers.Authorization?.slice(7)) })
  })
  const originals = new Map()
  function install(name, value) {
    originals.set(name, Object.getOwnPropertyDescriptor(globalThis, name))
    Object.defineProperty(globalThis, name, { value, configurable: true })
  }
  install('localStorage', { getItem: key => storage.get(key) ?? null, setItem: (key, value) => storage.set(key, value), removeItem: key => storage.delete(key) })
  install('location', { pathname: '/login', search: '', hash: '', assign(path) { this.destination = path } })
  install('history', { replaceState(_state, _unused, path) { location.search = new URL(path, 'https://localhost').search } })
  install('navigator', { locks: { request: (name, action) => {
    const result = (lockQueues.get(name) || Promise.resolve()).then(action)
    lockQueues.set(name, result.catch(() => {}))
    return result
  } } })
  install('BroadcastChannel', class extends EventTarget {
    constructor() { super(); channels.push(this) }
    close() { this.closed = true }
    postMessage(data) {
      if (data.kind === 'token') firstToken ??= structuredClone(data)
      for (const other of channels) {
        if (other === this || other.closed) continue
        const deliver = () => other.dispatchEvent(new MessageEvent('message', { data: structuredClone(data) }))
        if (delayTokens && data.kind === 'token' && data.session.version > 0) held.push(deliver)
        else queueMicrotask(deliver)
      }
    }
  })
  context.after(() => {
    for (const [name, descriptor] of originals) {
      if (descriptor) Object.defineProperty(globalThis, name, descriptor)
      else delete globalThis[name]
    }
  })
  const tab = async (reloaded, vite) => {
    if (!originals.has('window')) install('window', undefined)
    Object.defineProperty(globalThis, 'window', { configurable: true, value: new EventTarget() })
    const tabStorage = reloaded ? tabs.get(reloaded).storage : new Map()
    if (!originals.has('sessionStorage')) install('sessionStorage', undefined)
    Object.defineProperty(globalThis, 'sessionStorage', { configurable: true, value: {
      getItem: key => tabStorage.get(key) ?? null,
      setItem: (key, value) => tabStorage.set(key, value),
      removeItem: key => tabStorage.delete(key),
    } })
    const module = vite ? await vite.ssrLoadModule('/src/auth/session.js')
      : await import(`../src/auth/session.js?tab=${crypto.randomUUID()}`)
    channels.at(-1).storage = tabStorage
    tabs.set(module, channels.at(-1))
    return module
  }
  return {
    tab,
    requests,
    socialLogin(name = '소셜 점주') { account = name; role = 'OWNER'; serverSid = crypto.randomUUID(); cookieValid = true },
    expireCookie() { cookieValid = false },
    loseCompleteResponse() { brokenComplete = true },
    rejectComplete(status, code) { completeFailure = { status, code } },
    returnTo(tab, result) { location.search = `?social=${result}`; return tab.initializeSocialAuth() },
    login: (tab, email) => tab.signIn('owner', { email, password: 'password' }),
    get refreshes() { return refreshes },
    failLoginAfterCookie() { brokenLogin = true },
    failRefresh(kind) { refreshFailure = kind },
    close(tab) { tabs.get(tab).close() },
    metadata: () => JSON.parse(storage.get('stockflow.auth.state')),
    delayTokens() { delayTokens = true },
    replayOldToken() { channels.forEach(channel => channel.dispatchEvent(new MessageEvent('message', { data: firstToken }))) },
    deliverTokens() { delayTokens = false; held.splice(0).forEach(deliver => deliver()) },
  }
}

test('new login resets the other tab and verifies B before allowing business requests', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  await tick()
  const generation = a.getSessionSnapshot().generation
  const verification = deferred()
  const original = globalThis.fetch
  context.mock.method(globalThis, 'fetch', (path, options) => path.endsWith('/me') && tokenAccount(options.headers.Authorization.slice(7)) === 'B'
    ? verification.promise.then(() => Response.json({ data: { accountId: 'B' } })) : original(path, options))
  const signingIn = env.login(b, 'B')
  await tick()
  assert.notEqual(a.getSessionSnapshot().generation, generation)
  assert.equal(a.getSessionSnapshot().status, 'checking')
  assert.equal(a.getSessionSnapshot().account, undefined)
  let usedToken
  await assert.rejects(a.requestWithSession(async token => { usedToken = token }), error => error.code === 'SESSION_CHANGED')
  assert.equal(usedToken, undefined)
  verification.resolve()
  await signingIn
  assert.equal(await a.requestWithSession(async token => { usedToken = token; return 'done' }), 'done')
  assert.equal(tokenAccount(usedToken), 'B')
  assert.equal(a.getSessionSnapshot().account.accountId, 'B')
})

test('an A request is never retried with B credentials and late A results are discarded', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  const failed = deferred(), late = deferred(), used = []
  const first = a.requestWithSession(token => { used.push(token); return failed.promise })
  const second = a.requestWithSession(() => late.promise)
  const rejectedFirst = assert.rejects(first, error => error.code === 'SESSION_CHANGED')
  const rejectedSecond = assert.rejects(second, error => error.code === 'SESSION_CHANGED')
  await tick()
  await env.login(b, 'B')
  failed.reject(unauthenticated())
  late.resolve({ accountId: 'A' })
  await Promise.all([rejectedFirst, rejectedSecond])
  assert.equal(used.length, 1)
  assert.equal(tokenAccount(used[0]), 'A')
  assert.equal(env.refreshes, 0)
})

test('two tabs share one refresh even when token broadcasts arrive after lock release', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  await tick()
  const before = a.getSessionSnapshot()
  const rejection = deferred()
  const calls = new Map()
  const action = tab => tab.requestWithSession(async token => {
    const count = (calls.get(tab) ?? 0) + 1
    calls.set(tab, count)
    if (count === 1) { await rejection.promise; throw unauthenticated() }
    return token
  })
  const first = action(a), second = action(b)
  await tick()
  env.delayTokens()
  rejection.resolve()
  await tick()
  await tick()
  assert.equal(env.refreshes, 1)
  env.replayOldToken()
  await tick()
  assert.equal(a.getSessionSnapshot().status, 'authenticated')
  assert.equal(b.getSessionSnapshot().status, 'authenticated')
  env.deliverTokens()
  const [one, two] = await Promise.all([first, second])
  assert.equal(one, two)
  assert.equal(env.refreshes, 1)
  assert.equal(a.getSessionSnapshot().generation, before.generation)
  assert.equal(a.getSessionSnapshot().account, before.account)
})

test('logout clears every tab and discards an in-flight successful response', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  await tick()
  const late = deferred()
  const pending = b.requestWithSession(() => late.promise)
  const rejected = assert.rejects(pending, error => error.code === 'SESSION_CHANGED')
  await tick()
  await a.signOut()
  await tick()
  late.resolve('old account data')
  await rejected
  for (const tab of [a, b]) {
    assert.equal(tab.getSessionSnapshot().status, 'anonymous')
    assert.equal(tab.getSessionSnapshot().account, undefined)
    assert.equal(tab.getSessionSnapshot().notice, undefined)
  }
})

test('최초 비로그인 상태에서 갱신 쿠키가 없으면 만료 안내를 표시하지 않는다', async context => {
  const env = await browser(context)
  const tab = await env.tab()

  env.expireCookie()
  await assert.rejects(tab.restoreSession(), error => error.code === 'UNAUTHENTICATED')

  assert.equal(tab.getSessionSnapshot().status, 'anonymous')
  assert.equal(tab.getSessionSnapshot().notice, undefined)
})

test('failed refresh ends the shared login and queued requests do not refresh again', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  await tick()
  const original = globalThis.fetch
  let refreshes = 0
  context.mock.method(globalThis, 'fetch', (path, options) => {
    if (path.endsWith('/refresh')) {
      refreshes++
      return errorResponse(401, 'UNAUTHENTICATED')
    }
    return original(path, options)
  })
  await Promise.allSettled([a, b].map(tab => tab.requestWithSession(async () => { throw unauthenticated() })))
  await tick()
  assert.equal(refreshes, 1)
  assert.equal(a.getSessionSnapshot().status, 'anonymous')
  assert.equal(b.getSessionSnapshot().status, 'anonymous')
  assert.equal(a.getSessionSnapshot().notice?.kind, 'expired')
  assert.equal(a.getSessionSnapshot().notice?.message, '인증이 만료되었습니다. 다시 로그인해 주세요.')
  assert.equal(b.getSessionSnapshot().notice?.kind, 'expired')

  await env.login(b, 'B')
  await tick()

  for (const tab of [a, b]) {
    assert.equal(tab.getSessionSnapshot().status, 'authenticated')
    assert.equal(tab.getSessionSnapshot().account.accountId, 'B')
    assert.equal(tab.getSessionSnapshot().notice, undefined)
  }
})

test('403 and non-401 errors never refresh', async context => {
  const env = await browser(context), a = await env.tab()
  await env.login(a, 'A')
  for (const [status, code] of [[403, 'ACCESS_DENIED'], [500, 'UNAUTHENTICATED']]) {
    await assert.rejects(a.requestWithSession(async () => { throw new ApiError(status, { code }) }))
  }
  assert.equal(env.refreshes, 0)
})

test('two newly opened tabs restore one shared login with a single cookie refresh', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await Promise.all([a.restoreSession(), b.restoreSession()])
  assert.equal(env.refreshes, 1)
  assert.equal(a.getSessionSnapshot().generation, b.getSessionSnapshot().generation)
  assert.equal(a.getSessionSnapshot().account.accountId, 'A')
  assert.equal(b.getSessionSnapshot().status, 'authenticated')
})

test('two tabs with expired access tokens refresh once without resetting account state', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  let now = Date.now()
  context.mock.method(Date, 'now', () => now)
  await env.login(a, 'A')
  await tick()
  const before = a.getSessionSnapshot()
  now += 901000
  const tokens = await Promise.all([a, b].map(tab => tab.requestWithSession(async token => token)))
  assert.equal(env.refreshes, 1)
  assert.equal(tokens[0], tokens[1])
  assert.equal(a.getSessionSnapshot(), before)
})

test('lost login response blocks A requests and recovers the cookie owner B as a new generation', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  await tick()
  const generation = a.getSessionSnapshot().generation
  const late = deferred(), failed = deferred(), used = []
  const oldSuccess = a.requestWithSession(() => late.promise)
  const oldFailure = a.requestWithSession(token => { used.push(token); return failed.promise })
  const rejected = [oldSuccess, oldFailure].map(promise => assert.rejects(promise, error => error.code === 'SESSION_CHANGED'))
  await tick()
  env.failLoginAfterCookie()
  await assert.rejects(env.login(b, 'B'))
  await assert.rejects(a.requestWithSession(async () => 'must not run'), error => error.code === 'SESSION_CHANGED')
  await a.restoreSession()
  assert.notEqual(a.getSessionSnapshot().generation, generation)
  assert.equal(a.getSessionSnapshot().account.accountId, 'B')
  late.resolve('A data')
  failed.reject(unauthenticated())
  await Promise.all(rejected)
  assert.equal(used.length, 1)
  assert.equal(tokenAccount(used[0]), 'A')
})

for (const failure of ['server', 'network']) {
  test(`transient ${failure} refresh failure is recoverable without ending the generation or retry loops`, async context => {
    const env = await browser(context), a = await env.tab(), b = await env.tab()
    let now = Date.now()
    context.mock.method(Date, 'now', () => now)
    await env.login(a, 'A')
    await tick()
    const generation = a.getSessionSnapshot().generation
    now += 901000
    env.failRefresh(failure)
    const results = await Promise.allSettled([a, b].map(tab => tab.requestWithSession(async () => 'ok')))
    assert.ok(results.every(result => result.status === 'rejected'))
    assert.equal(env.refreshes, 1)
    assert.notEqual(env.metadata().status, 'ended')
    const failedTab = [a, b][results.findIndex(result => result.reason.code !== 'AUTH_RECOVERY_REQUIRED')]
    const snapshot = failedTab.getSessionSnapshot()
    assert.equal(snapshot.error.code, 'AUTH_RECOVERY_REQUIRED')
    assert.equal(snapshot.error.traceId, failure === 'server' ? 'test' : undefined)
    assert.equal(env.metadata().traceId, undefined)
    await a.restoreSession()
    assert.equal(env.refreshes, 2)
    assert.equal(a.getSessionSnapshot().generation, generation)
    assert.equal(a.getSessionSnapshot().account.accountId, 'A')
    assert.equal(a.getSessionSnapshot().error, undefined)
    assert.equal(await a.requestWithSession(async token => tokenAccount(token)), 'A')
  })
}

for (const closeOwner of [true, false]) {
  test(`missing token delivery recovers from current cookie when owner ${closeOwner ? 'closes' : 'stays open'}`, async context => {
    const env = await browser(context), a = await env.tab(), b = await env.tab()
    await env.login(a, 'A')
    await tick()
    const generation = a.getSessionSnapshot().generation
    const gate = deferred(), calls = new Map()
    const action = tab => tab.requestWithSession(async token => {
      const count = (calls.get(tab) ?? 0) + 1
      calls.set(tab, count)
      if (count === 1) { await gate.promise; throw unauthenticated() }
      return token
    })
    env.delayTokens()
    const owner = action(a), peer = action(b)
    const recovered = peer.then(token => ({ token }), error => ({ error }))
    await tick()
    gate.resolve()
    await owner
    if (closeOwner) env.close(a)
    const result = await recovered
    assert.equal(result.error, undefined)
    assert.equal(b.getSessionSnapshot().status, 'authenticated')
    assert.equal(b.getSessionSnapshot().generation, generation)
    assert.equal(b.getSessionSnapshot().account.accountId, 'A')
    assert.equal(env.refreshes, 2)
    env.deliverTokens()
    await tick()
    assert.equal(await b.requestWithSession(async token => tokenAccount(token)), 'A')
    assert.equal(env.refreshes, 2)
  })
}

test('a new browser tab restores a persisted rotating state after the owner disappeared', async context => {
  const env = await browser(context), a = await env.tab()
  await env.login(a, 'A')
  const generation = a.getSessionSnapshot().generation
  const stored = env.metadata()
  localStorage.setItem('stockflow.auth.state', JSON.stringify({ ...stored, status: 'rotating', uncertain: true }))
  env.close(a)
  const reopened = await env.tab()
  await reopened.restoreSession()
  assert.equal(reopened.getSessionSnapshot().status, 'authenticated')
  assert.equal(reopened.getSessionSnapshot().generation, generation)
  assert.equal(env.metadata().status, 'ready')
  assert.equal(env.refreshes, 1)
})

test('restoration queued during a failed login does not automatically repeat its cookie request', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  await tick()
  let queued
  const unsubscribe = a.subscribeSession(() => {
    if (a.getSessionSnapshot().status === 'checking' && !queued) {
      queued = b.restoreSession().then(() => 'unexpected success', error => error.code)
    }
  })
  env.failLoginAfterCookie()
  await assert.rejects(env.login(b, 'B'))
  await tick()
  assert.equal(await queued, 'AUTH_RECOVERY_REQUIRED')
  assert.equal(env.refreshes, 0)
  unsubscribe()
  await a.restoreSession()
  assert.equal(env.refreshes, 1)
  assert.equal(a.getSessionSnapshot().account.accountId, 'B')
})

test('a late account-check 401 uses the latest version without ending the login', async context => {
  const env = await browser(context), a = await env.tab()
  const oldResponse = deferred(), checking = deferred(), original = globalThis.fetch
  let first = true
  const checkedTokens = []
  context.mock.method(globalThis, 'fetch', (path, options) => {
    if (path.endsWith('/me')) {
      checkedTokens.push(options.headers.Authorization)
      if (first) { first = false; checking.resolve(); return oldResponse.promise }
    }
    return original(path, options)
  })
  const signingIn = env.login(a, 'A').then(() => ({ ok: true }), error => ({ error }))
  await checking.promise
  const generation = env.metadata().generation
  const b = await env.tab()
  await b.restoreSession()
  let calls = 0
  await b.requestWithSession(async token => { if (++calls === 1) throw unauthenticated(); return token })
  assert.equal(env.metadata().version, 1)
  oldResponse.resolve(errorResponse(401, 'UNAUTHENTICATED'))
  const result = await signingIn
  assert.equal(result.error, undefined)
  assert.equal(a.getSessionSnapshot().status, 'authenticated')
  assert.equal(a.getSessionSnapshot().generation, generation)
  assert.equal(a.getSessionSnapshot().account.accountId, 'A')
  assert.notEqual(checkedTokens[0], checkedTokens.at(-1))
  assert.equal(env.refreshes, 1)
})

test('a late 401 from the business retry does not end a newer version or replay a third time', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  await tick()
  const generation = env.metadata().generation
  const retry = deferred(), reachedRetry = deferred()
  let calls = 0
  const pending = a.requestWithSession(async () => {
    if (++calls === 1) throw unauthenticated()
    reachedRetry.resolve()
    return retry.promise
  })
  const rejected = assert.rejects(pending, error => error.status === 401)
  await reachedRetry.promise
  let peerCalls = 0
  await b.requestWithSession(async () => { if (++peerCalls === 1) throw unauthenticated(); return 'ok' })
  assert.equal(env.metadata().version, 2)
  retry.reject(unauthenticated())
  await rejected
  await tick()
  assert.equal(calls, 2)
  assert.equal(env.refreshes, 2)
  assert.notEqual(env.metadata().status, 'ended')
  for (const tab of [a, b]) {
    assert.equal(tab.getSessionSnapshot().generation, generation)
    assert.equal(tab.getSessionSnapshot().status, 'authenticated')
  }
})

test('retry failure queued behind an account switch cannot end the old or new login', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  await tick()
  const retry = deferred(), reachedRetry = deferred(), lockEntered = deferred(), release = deferred()
  let calls = 0
  const pending = a.requestWithSession(async () => {
    if (++calls === 1) throw unauthenticated()
    reachedRetry.resolve()
    return retry.promise
  })
  const rejected = assert.rejects(pending, error => error.code === 'SESSION_CHANGED')
  await reachedRetry.promise
  const held = navigator.locks.request('stockflow.auth.cookie', async () => { lockEntered.resolve(); await release.promise })
  await lockEntered.promise
  const switched = env.login(b, 'B')
  retry.reject(unauthenticated())
  await tick()
  const statusWhileLocked = env.metadata().status
  release.resolve()
  await held
  await switched
  await rejected
  assert.notEqual(statusWhileLocked, 'ended')
  assert.equal(calls, 2)
  assert.equal(b.getSessionSnapshot().account.accountId, 'B')
  assert.equal(b.getSessionSnapshot().status, 'authenticated')
})

test('current-token account 401s remain bounded and recoverable when refresh confirms a valid login', async context => {
  const env = await browser(context), a = await env.tab(), original = globalThis.fetch
  let checks = 0
  context.mock.method(globalThis, 'fetch', (path, options) => {
    if (path.endsWith('/me') && ++checks <= 2) return errorResponse(401, 'UNAUTHENTICATED')
    return original(path, options)
  })
  await assert.rejects(env.login(a, 'A'), error => error.status === 401)
  assert.equal(checks, 2)
  assert.equal(env.refreshes, 2)
  assert.notEqual(env.metadata().status, 'ended')
  await a.restoreSession()
  assert.equal(checks, 3)
  assert.equal(env.refreshes, 2)
  assert.equal(a.getSessionSnapshot().status, 'authenticated')
})

test('a current-token business retry 401 confirms validity without a third business call', async context => {
  const env = await browser(context), a = await env.tab()
  await env.login(a, 'A')
  let calls = 0
  await assert.rejects(a.requestWithSession(async () => { calls++; throw unauthenticated() }), error => error.status === 401)
  assert.equal(calls, 2)
  assert.equal(env.refreshes, 2)
  assert.notEqual(env.metadata().status, 'ended')
  assert.equal(a.getSessionSnapshot().status, 'authenticated')
})

test('소셜 시작은 두 탭의 인증 변경과 업무 요청을 차단하고 이전 응답을 버린다', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await env.login(a, 'A')
  await tick()
  const late = deferred()
  const old = a.requestWithSession(() => late.promise)
  const rejected = assert.rejects(old, error => error.code === 'SESSION_CHANGED')
  await tick()
  await b.startSocial('google')
  await tick()
  assert.equal(location.destination, '/api/auth/social/google/start')
  assert.equal(a.getSessionSnapshot().status, 'social')
  const before = env.requests.length
  for (const action of [() => env.login(a, 'B'), () => a.signOut(), () => a.restoreSession(),
    () => a.requestWithSession(() => assert.fail('업무 요청 실행')), () => a.startSocial('naver')]) {
    await assert.rejects(action(), error => error.code === 'SOCIAL_AUTH_PENDING')
  }
  assert.equal(env.requests.length, before)
  late.resolve('이전 계정 정보')
  await rejected
})

async function afterStaffLogout(env) {
  const tab = await env.tab()
  await tab.signIn('staff', { loginId: 'staff01', password: 'password' })
  await tab.signOut()
  env.expireCookie()
  assert.equal(tab.lastLoginRole(), 'staff')
  return tab
}

for (const provider of ['google', 'naver']) {
  test(`점원 로그아웃 후 ${provider} 로그인과 계정 확인이 완료되면 점주 유형을 기억한다`, async context => {
    const env = await browser(context), tab = await afterStaffLogout(env)
    await tab.startSocial(provider)
    env.socialLogin()
    await env.returnTo(tab, 'success')
    assert.equal(tab.getSessionSnapshot().account.role, 'OWNER')
    await tab.signOut()
    assert.equal((await env.tab()).lastLoginRole(), 'owner')
  })
}

test('점원 로그아웃 후 소셜 추가 가입이 완료된 시점에만 점주 유형을 기억한다', async context => {
  const env = await browser(context), tab = await afterStaffLogout(env)
  await tab.startSocial('naver')
  await env.returnTo(tab, 'email_required')
  assert.equal(tab.lastLoginRole(), 'staff')
  await tab.completeSocial(tab.getSessionSnapshot().social.id, { email: 'owner@example.test', verificationToken: 'proof' })
  assert.equal(tab.getSessionSnapshot().account.role, 'OWNER')
  await tab.signOut()
  assert.equal((await env.tab()).lastLoginRole(), 'owner')
})

test('소셜 로그인 계정 확인 실패와 기존 세션 복구는 마지막 유형을 변경하지 않는다', async context => {
  const env = await browser(context), tab = await afterStaffLogout(env)
  await tab.startSocial('google')
  env.socialLogin()
  const fetch = globalThis.fetch
  const failure = context.mock.method(globalThis, 'fetch', (path, options) =>
    path === '/api/auth/me' ? errorResponse(500, 'INTERNAL_ERROR') : fetch(path, options))
  await assert.rejects(env.returnTo(tab, 'success'), error => error.code === 'INTERNAL_ERROR')
  failure.mock.restore()
  assert.equal(tab.lastLoginRole(), 'staff')
  await tab.restoreSession()
  assert.equal(tab.getSessionSnapshot().status, 'authenticated')
  assert.equal(tab.lastLoginRole(), 'staff')
})

for (const result of ['cancelled', 'failed']) {
  test(`소셜 ${result} 직후 점주 탭과 소셜 버튼을 표시하고 점원 저장값은 유지한다`, async context => {
    const { createServer } = await import('vite')
    const { createElement } = await import('react')
    const { renderToStaticMarkup } = await import('react-dom/server')
    const vite = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
    context.after(() => vite.close())
    const env = await browser(context), tab = await afterStaffLogout(env)
    await tab.startSocial('google')
    const returned = await env.tab(tab, vite)
    await env.returnTo(returned, result)
    assert.equal(returned.getSessionSnapshot().notice.kind, result)
    const { LoginPage } = await vite.ssrLoadModule('/src/pages/login/LoginPage.jsx')
    const html = renderToStaticMarkup(createElement(LoginPage))
    assert.match(html, /aria-pressed="true"[^>]*>점주</)
    assert.match(html, /Google 로그인/)
    assert.match(html, /네이버 로그인/)
    assert.equal(localStorage.getItem('stockflow.auth.lastRole'), 'staff')
    assert.equal((await env.tab()).lastLoginRole(), 'staff')
  })
}

test('소셜 성공은 남아 있는 A 토큰 대신 새 쿠키의 B 계정을 확인하며 중복 복구하지 않는다', async context => {
  const env = await browser(context), a = await env.tab()
  await env.login(a, 'A')
  const generation = a.getSessionSnapshot().generation
  await a.startSocial('naver')
  env.socialLogin('B')
  const reloaded = await env.tab(a)
  location.search = '?social=success'
  await Promise.all([reloaded.initializeSocialAuth(), reloaded.initializeSocialAuth()])
  assert.equal(location.search, '')
  assert.equal(env.refreshes, 1)
  assert.equal(reloaded.getSessionSnapshot().account.accountId, 'B')
  assert.notEqual(reloaded.getSessionSnapshot().generation, generation)
  assert.equal(env.requests.at(-1).path, '/api/auth/me')
})

for (const result of ['cancelled', 'failed']) {
  test(`소셜 ${result} 반환은 기존 쿠키를 재확인하고 세션을 복구한다`, async context => {
    const env = await browser(context), a = await env.tab()
    await env.login(a, 'A')
    await a.startSocial('google')
    await env.returnTo(a, result)
    assert.equal(env.refreshes, 1)
    assert.equal(a.getSessionSnapshot().account.accountId, 'A')
    assert.equal(a.getSessionSnapshot().notice.kind, result)
  })

  test(`소셜 ${result} 복구 안내는 같은 흐름에 유지하고 다른 탭의 새 로그인 세대에서 제거한다`, async context => {
    const env = await browser(context), a = await env.tab(), b = await env.tab()
    await env.login(a, 'A')
    await a.startSocial('google')
    await env.returnTo(a, result)
    const recovered = a.getSessionSnapshot()
    assert.equal(recovered.status, 'authenticated')
    assert.equal(recovered.account.accountId, 'A')
    assert.equal(recovered.notice.kind, result)
    await a.requestWithSession(async () => '동일 세대 요청')
    assert.equal(a.getSessionSnapshot().notice.kind, result)

    await env.login(b, 'B')
    await tick()
    const switched = a.getSessionSnapshot()
    assert.notEqual(switched.generation, recovered.generation)
    assert.equal(switched.account.accountId, 'B')
    assert.equal(switched.notice, undefined)
    await a.requestWithSession(async () => '새 세대 요청')
    assert.equal(a.getSessionSnapshot().notice, undefined)
  })
}

test('취소 시 기존 쿠키가 만료됐으면 익명 상태로 돌아가고 재시작할 수 있다', async context => {
  const env = await browser(context), a = await env.tab()
  await a.startSocial('google')
  env.expireCookie()
  await env.returnTo(a, 'cancelled')
  assert.equal(a.getSessionSnapshot().status, 'anonymous')
  await a.startSocial('naver')
  assert.equal(location.destination, '/api/auth/social/naver/start')
})

test('이메일 누락 상태는 새로고침해도 20분 기한을 연장하지 않고 완료 요청만 로그인에 사용한다', async context => {
  const env = await browser(context), a = await env.tab()
  let now = Date.now()
  context.mock.method(Date, 'now', () => now)
  await a.startSocial('google')
  await env.returnTo(a, 'email_required')
  const social = a.getSessionSnapshot().social
  assert.equal(social.phase, 'email')
  assert.equal(social.expiresAt, now + 20 * 60 * 1000)
  now += 60000
  const reloaded = await env.tab(a)
  await reloaded.initializeSocialAuth()
  assert.equal(reloaded.getSessionSnapshot().social.expiresAt, social.expiresAt)
  assert.equal(env.refreshes, 0)
  await reloaded.completeSocial(social.id, { email: 'owner@example.com', verificationToken: '확인 증명' })
  assert.equal(reloaded.getSessionSnapshot().account.accountId, '소셜 점주')
  assert.deepEqual(env.requests.find(item => item.path.endsWith('/social/complete')).body,
    { email: 'owner@example.com', verificationToken: '확인 증명' })
  assert.equal(env.requests.at(-1).path, '/api/auth/me')
  assert.ok(!JSON.stringify(env.metadata()).includes('accessToken'))
  assert.ok(!JSON.stringify(env.metadata()).includes('확인 증명'))
})

test('가입 완료 응답 유실은 POST를 재전송하지 않고 새 쿠키를 복구한다', async context => {
  const env = await browser(context), a = await env.tab()
  await a.startSocial('naver')
  await env.returnTo(a, 'email_required')
  env.loseCompleteResponse()
  await a.completeSocial(a.getSessionSnapshot().social.id, { email: 'a@example.com', verificationToken: 'proof' })
  assert.equal(env.requests.filter(item => item.path.endsWith('/social/complete')).length, 1)
  assert.equal(env.refreshes, 1)
  assert.equal(a.getSessionSnapshot().account.accountId, '소셜 점주')
})

for (const [phase, minutes] of [['authorizing', 10], ['email', 20]]) {
  test(`${phase} 기한 만료 시 완료 요청을 차단하고 명시적으로 쿠키 복구할 수 있다`, async context => {
    const env = await browser(context), a = await env.tab()
    let now = Date.now()
    context.mock.method(Date, 'now', () => now)
    await env.login(a, 'A')
    await a.startSocial('google')
    if (phase === 'email') await env.returnTo(a, 'email_required')
    const social = a.getSessionSnapshot().social
    now += minutes * 60 * 1000
    await assert.rejects(a.completeSocial(social.id, {}), error => error.code === 'SOCIAL_AUTH_EXPIRED')
    assert.equal(env.requests.filter(item => item.path.endsWith('/social/complete')).length, 0)
    await a.recoverSocial(social.id)
    assert.equal(a.getSessionSnapshot().account.accountId, 'A')
  })
}

test('교체된 소셜 흐름의 늦은 반환은 최신 흐름을 변경하지 않는다', async context => {
  const env = await browser(context), a = await env.tab(), b = await env.tab()
  await a.startSocial('google')
  const old = a.getSessionSnapshot().social.id
  env.expireCookie()
  await b.recoverSocial(old)
  await b.startSocial('naver')
  const latest = b.getSessionSnapshot().social.id
  await env.returnTo(a, 'success')
  assert.equal(env.metadata().social.id, latest)
  assert.equal(env.metadata().social.phase, 'authorizing')
  assert.equal(env.refreshes, 1)
})

test('조작되거나 시작 기록 없는 성공 쿼리는 로그인 복구를 실행하지 않는다', async context => {
  const env = await browser(context), a = await env.tab()
  await env.returnTo(a, 'success')
  assert.equal(env.refreshes, 0)
  assert.equal(a.getSessionSnapshot().status, 'anonymous')
})

for (const [status, code, phase] of [[400, 'EMAIL_VERIFICATION_INVALID', 'email'], [401, 'UNAUTHENTICATED', 'expired'], [403, 'ACCESS_DENIED', 'email']]) {
  test(`소셜 가입 ${code} 오류는 로그인하지 않고 복구 가능한 단계에 남는다`, async context => {
    const env = await browser(context), a = await env.tab()
    await a.startSocial('google')
    await env.returnTo(a, 'email_required')
    const id = a.getSessionSnapshot().social.id
    env.rejectComplete(status, code)
    await assert.rejects(a.completeSocial(id, { email: 'a@example.com', verificationToken: 'proof' }), error => error.code === code)
    assert.equal(a.getSessionSnapshot().status, 'social')
    assert.equal(a.getSessionSnapshot().social.phase, phase)
    assert.equal(env.refreshes, 0)
  })
}

test('복구 통신 실패는 인증 차단을 유지하며 사용자가 다시 확인할 수 있다', async context => {
  const env = await browser(context), a = await env.tab()
  await env.login(a, 'A')
  await a.startSocial('google')
  const id = a.getSessionSnapshot().social.id
  env.failRefresh('network')
  await assert.rejects(env.returnTo(a, 'failed'))
  assert.equal(a.getSessionSnapshot().social.phase, 'recoverable')
  await assert.rejects(env.login(a, 'B'), error => error.code === 'SOCIAL_AUTH_PENDING')
  await a.recoverSocial(id)
  assert.equal(a.getSessionSnapshot().account.accountId, 'A')
})

test('가입 완료 중 탭을 닫고 다시 열면 POST 대신 쿠키를 우선 복구한다', async context => {
  const env = await browser(context), a = await env.tab()
  await a.startSocial('google')
  await env.returnTo(a, 'email_required')
  const current = env.metadata()
  localStorage.setItem('stockflow.auth.state', JSON.stringify({ ...current, social: { ...current.social, phase: 'completing' } }))
  env.socialLogin('완료된 계정')
  const reloaded = await env.tab(a)
  await reloaded.initializeSocialAuth()
  assert.equal(reloaded.getSessionSnapshot().account.accountId, '완료된 계정')
  assert.equal(env.refreshes, 1)
  assert.equal(env.requests.filter(item => item.path.endsWith('/social/complete')).length, 0)
})

test('성공 반환의 쿠키가 무효하면 로그인 실패 안내와 두 제공자 재시작 상태로 돌아간다', async context => {
  const env = await browser(context), a = await env.tab()
  await a.startSocial('naver')
  env.expireCookie()
  await env.returnTo(a, 'success')
  assert.equal(a.getSessionSnapshot().status, 'anonymous')
  assert.equal(a.getSessionSnapshot().notice.kind, 'failed')
})

test('같은 계정 쿠키를 복구한 뒤에도 소셜 시작 전의 업무 결과는 폐기한다', async context => {
  const env = await browser(context), a = await env.tab()
  await env.login(a, 'A')
  const late = deferred()
  const old = a.requestWithSession(() => late.promise)
  const rejected = assert.rejects(old, error => error.code === 'SESSION_CHANGED')
  await tick()
  await a.startSocial('google')
  await env.returnTo(a, 'cancelled')
  late.resolve('이전 결과')
  await rejected
  assert.equal(a.getSessionSnapshot().account.accountId, 'A')
})
