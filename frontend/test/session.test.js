import assert from 'node:assert/strict'
import test from 'node:test'
import { ApiError } from '../src/api/ApiError.js'

const deferred = () => {
  let resolve, reject
  const promise = new Promise((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}
const tick = () => new Promise(resolve => setImmediate(resolve))
const unauthenticated = () => new ApiError(401, { code: 'UNAUTHENTICATED' })
const tokenAccount = token => JSON.parse(Buffer.from(token.split('.')[1], 'base64url')).sub

// Independent module instances represent tabs; only storage, locks, cookie and channel are shared.
async function browser(context) {
  const channels = []
  const storage = new Map()
  const events = new EventTarget()
  let queue = Promise.resolve()
  let account = 'A', serverSid = crypto.randomUUID(), tokenNumber = 0, refreshes = 0, delayTokens = false, firstToken
  let brokenLogin = false, refreshFailure
  const tabs = new Map()
  const held = []
  const accounts = new Map()
  context.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path.endsWith('/login') || path.endsWith('/refresh')) {
      if (path.endsWith('/login')) {
        account = JSON.parse(options.body).email
        serverSid = crypto.randomUUID()
      } else {
        refreshes++
        if (refreshFailure) {
          const failure = refreshFailure
          refreshFailure = undefined
          if (failure === 'network') throw new TypeError('connection lost')
          return Response.json({ code: 'INTERNAL_ERROR' }, { status: 500 })
        }
      }
      const accessToken = `e30.${Buffer.from(JSON.stringify({ sid: serverSid, sub: account, nonce: ++tokenNumber })).toString('base64url')}.test`
      accounts.set(accessToken, account)
      if (path.endsWith('/login') && brokenLogin) {
        brokenLogin = false
        return new Response('truncated response', { status: 200 })
      }
      return Response.json({ data: { accessToken, expiresIn: 900 } })
    }
    if (path.endsWith('/logout')) return new Response(null, { status: 204 })
    const name = accounts.get(options.headers.Authorization?.slice(7))
    return Response.json({ data: { accountId: name, displayName: name } })
  })
  const originals = new Map()
  function install(name, value) {
    originals.set(name, Object.getOwnPropertyDescriptor(globalThis, name))
    Object.defineProperty(globalThis, name, { value, configurable: true })
  }
  install('localStorage', { getItem: key => storage.get(key) ?? null, setItem: (key, value) => storage.set(key, value), removeItem: key => storage.delete(key) })
  install('window', events)
  install('navigator', { locks: { request: (_name, action) => {
    const result = queue.then(action)
    queue = result.catch(() => {})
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
  const tab = async () => {
    const module = await import(`../src/auth/session.js?tab=${crypto.randomUUID()}`)
    tabs.set(module, channels.at(-1))
    return module
  }
  return {
    tab,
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
  }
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
      return Response.json({ code: 'UNAUTHENTICATED' }, { status: 401 })
    }
    return original(path, options)
  })
  await Promise.allSettled([a, b].map(tab => tab.requestWithSession(async () => { throw unauthenticated() })))
  await tick()
  assert.equal(refreshes, 1)
  assert.equal(a.getSessionSnapshot().status, 'anonymous')
  assert.equal(b.getSessionSnapshot().status, 'anonymous')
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
    await a.restoreSession()
    assert.equal(env.refreshes, 2)
    assert.equal(a.getSessionSnapshot().generation, generation)
    assert.equal(a.getSessionSnapshot().account.accountId, 'A')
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
  oldResponse.resolve(Response.json({ code: 'UNAUTHENTICATED' }, { status: 401 }))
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
    if (path.endsWith('/me') && ++checks <= 2) return Response.json({ code: 'UNAUTHENTICATED' }, { status: 401 })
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
