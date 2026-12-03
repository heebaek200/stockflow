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

// Independent module instances represent tabs; only storage, locks, cookie and channel are shared.
async function browser(context) {
  const channels = []
  const storage = new Map()
  const events = new EventTarget()
  let queue = Promise.resolve()
  let account = 'A', tokenNumber = 0, refreshes = 0, delayTokens = false, firstToken
  const held = []
  const accounts = new Map()
  context.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path.endsWith('/login') || path.endsWith('/refresh')) {
      if (path.endsWith('/login')) account = JSON.parse(options.body).email
      else refreshes++
      const accessToken = `${account}:${++tokenNumber}`
      accounts.set(accessToken, account)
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
  install('localStorage', { getItem: key => storage.get(key) ?? null, setItem: (key, value) => storage.set(key, value) })
  install('window', events)
  install('navigator', { locks: { request: (_name, action) => {
    const result = queue.then(action)
    queue = result.catch(() => {})
    return result
  } } })
  install('BroadcastChannel', class extends EventTarget {
    constructor() { super(); channels.push(this) }
    postMessage(data) {
      if (data.kind === 'token') firstToken ??= structuredClone(data)
      for (const other of channels) {
        if (other === this) continue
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
  const tab = () => import(`../src/auth/session.js?tab=${crypto.randomUUID()}`)
  return {
    tab,
    login: (tab, email) => tab.signIn('owner', { email, password: 'password' }),
    get refreshes() { return refreshes },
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
  context.mock.method(globalThis, 'fetch', (path, options) => path.endsWith('/me') && options.headers.Authorization.startsWith('Bearer B:')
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
  assert.match(usedToken, /^B:/)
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
  assert.match(used[0], /^A:/)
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
