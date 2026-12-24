import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const { window } = new JSDOM('<div id="root"></div>', { url: 'https://localhost/account' })
for (const name of ['window', 'document', 'history', 'location', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? window : window[name] })
}
let lockQueue = Promise.resolve()
Object.defineProperty(globalThis, 'navigator', {
  configurable: true, value: { userAgent: window.navigator.userAgent, locks: { request(_name, callback) {
    const next = lockQueue.then(callback)
    lockQueue = next.catch(() => {})
    return next
  } } },
})
globalThis.BroadcastChannel = class { addEventListener() {} removeEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true

const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, ws: false }, appType: 'custom' })
test.after(async () => { await vite.close(); window.close() })
const { App } = await vite.ssrLoadModule('/src/app/App.jsx')
const { signIn } = await vite.ssrLoadModule('/src/auth/session.js')
const target = document.getElementById('root')
const profile = () => target.querySelector('header .account-menu')
const summary = () => target.querySelector('.account-identity')
const noContent = () => new Response(null, { status: 204 })
const success = data => Response.json({ data })

async function renderAccount(context, { canChangePassword = true, pathname = '/account',
  readAccount = success, refreshSession = token => token(), handle }) {
  let displayName = '기존 점주'
  let sid = crypto.randomUUID()
  const token = () => {
    const claim = Buffer.from(JSON.stringify({ sid, nonce: crypto.randomUUID() })).toString('base64url')
    return success({ accessToken: `e30.${claim}.fixture`, expiresIn: 900 })
  }
  const requests = []
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    requests.push(url)
    const body = options.body ? JSON.parse(options.body) : undefined
    if (url === '/api/auth/owners/login') return token()
    if (url === '/api/auth/refresh') return refreshSession(token)
    if (url === '/api/auth/me') return readAccount({ accountId: 1, displayName, role: 'OWNER',
      ownerContext: { activeStoreIds: [], canChangePassword } })
    if (url === '/api/notifications' || url.startsWith('/api/notifications?')) {
      return success({ notifications: [], unreadCount: 0 })
    }
    return handle(url, options, body, name => { displayName = name }, () => { sid = crypto.randomUUID() })
  })
  localStorage.clear()
  history.replaceState(null, '', pathname)
  await signIn('owner', {})
  const root = createRoot(target)
  context.after(() => act(async () => root.unmount()))
  await act(async () => root.render(React.createElement(App)))
  return { requests, root }
}

async function fill(name, value) {
  const input = target.querySelector(`input[name="${name}"]`)
  assert.ok(input, name)
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(input, value)
    input.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
}

async function click(label, container = target) {
  const button = [...container.querySelectorAll('button')].find(item => item.textContent.trim() === label)
  assert.ok(button, label)
  await act(async () => button.click())
}

test('닉네임 저장 실패 시 기존 이름과 오류를 표시하고 성공 시 계정 화면과 헤더를 갱신한다', async context => {
  let attempts = 0
  const { requests, root } = await renderAccount(context, { handle(url, options, body, setName) {
    assert.equal(url, '/api/auth/owners/me/display-name')
    assert.equal(options.method, 'PUT')
    assert.deepEqual(body, { displayName: '새 닉네임' })
    if (++attempts === 1) return Response.json({
      code: 'INTERNAL_ERROR', message: '닉네임 저장에 실패했습니다.',
    }, { status: 500 })
    setName(body.displayName)
    return success(body)
  } })
  await fill('displayName', '  새 닉네임  ')
  await click('닉네임 저장')
  assert.match(profile().textContent, /기존 점주/)
  assert.match(summary().textContent, /기존 점주/)
  assert.equal(target.querySelector('[role="alert"]').textContent, '닉네임 저장에 실패했습니다.')

  await click('닉네임 저장')
  assert.equal(attempts, 2)
  assert.match(profile().textContent, /새 닉네임/)
  assert.match(summary().textContent, /새 닉네임/)
  assert.equal(target.querySelector('[role="alert"]'), null)

  // 새 페이지 런타임에는 메모리의 계정 정보가 없다. 인증 복구 후 서버에서 이름을 다시 읽는다.
  const fresh = await createServer({ server: { middlewareMode: true, ws: false }, appType: 'custom' })
  context.after(() => fresh.close())
  const { App: ReloadedApp } = await fresh.ssrLoadModule('/src/app/App.jsx')
  const { restoreSession } = await fresh.ssrLoadModule('/src/auth/session.js')
  const beforeReload = requests.length
  await restoreSession()
  await act(async () => root.render(React.createElement(ReloadedApp)))
  assert.deepEqual(requests.slice(beforeReload, beforeReload + 2), ['/api/auth/refresh', '/api/auth/me'])
  assert.match(profile().textContent, /새 닉네임/)
  assert.match(summary().textContent, /새 닉네임/)
})

test('닉네임이 저장된 뒤 응답이 끊기면 계정 조회로 확인하고 두 화면에 반영한다', async context => {
  const { requests } = await renderAccount(context, { handle(_url, _options, body, setName) {
    setName(body.displayName)
    throw new TypeError('Failed to fetch')
  } })
  const beforeSave = requests.length
  await fill('displayName', '새 닉네임')
  await click('닉네임 저장')

  assert.match(profile().textContent, /새 닉네임/)
  assert.match(summary().textContent, /새 닉네임/)
  assert.match(target.querySelector('main').textContent, /닉네임을 저장했습니다/)
  assert.deepEqual(requests.slice(beforeSave), ['/api/auth/owners/me/display-name', '/api/auth/me'])
})

test('닉네임 재조회 결과가 요청값과 다르면 서버 이름을 표시하고 입력값을 보존한다', async context => {
  const { requests } = await renderAccount(context, { handle(_url, _options, _body, setName) {
    setName('서버 닉네임')
    return new Response(null, { status: 504 })
  } })
  const beforeSave = requests.length
  await fill('displayName', '새 닉네임')
  await click('닉네임 저장')

  assert.match(profile().textContent, /서버 닉네임/)
  assert.match(summary().textContent, /서버 닉네임/)
  assert.equal(target.querySelector('input[name="displayName"]').value, '새 닉네임')
  assert.match(target.querySelector('main').textContent, /새 닉네임이 아직 확인되지 않았습니다/)
  assert.deepEqual(requests.slice(beforeSave), ['/api/auth/owners/me/display-name', '/api/auth/me'])
})

test('닉네임 저장 확인이 실패하면 다시 확인에서 조회만 수행한다', async context => {
  let reads = 0
  const { requests } = await renderAccount(context, {
    readAccount(account) {
      if (++reads === 2) throw new TypeError('Failed to fetch')
      return success(account)
    },
    handle(_url, _options, body, setName) {
      setName(body.displayName)
      throw new TypeError('Failed to fetch')
    },
  })
  const beforeSave = requests.length
  await fill('displayName', '새 닉네임')
  await click('닉네임 저장')

  assert.match(profile().textContent, /기존 점주/)
  assert.match(summary().textContent, /기존 점주/)
  assert.equal(target.querySelector('input[name="displayName"]').value, '새 닉네임')
  assert.equal(target.querySelector('[role="alert"]').textContent, '닉네임 저장 여부를 확인하지 못했습니다.')

  await click('다시 확인')
  assert.match(profile().textContent, /새 닉네임/)
  assert.match(summary().textContent, /새 닉네임/)
  assert.match(target.querySelector('main').textContent, /닉네임을 저장했습니다/)
  assert.deepEqual(requests.slice(beforeSave), ['/api/auth/owners/me/display-name', '/api/auth/me', '/api/auth/me'])
})

test('이메일 점주 비밀번호 변경은 새 쿠키를 갱신하고 로그인 화면으로 이동하지 않는다', async context => {
  const credentials = { currentPassword: crypto.randomUUID(), newPassword: crypto.randomUUID() }
  let changes = 0
  const { requests } = await renderAccount(context, { pathname: '/account/password', handle(url, options, body, _setName, replaceSession) {
    assert.equal(url, '/api/auth/owners/me/password')
    assert.equal(options.method, 'PUT')
    assert.deepEqual(body, credentials)
    if (++changes === 2) return Response.json({
      code: 'CURRENT_PASSWORD_INVALID', message: '현재 비밀번호가 일치하지 않습니다.',
    }, { status: 400 })
    replaceSession()
    return noContent()
  } })
  const beforeChange = requests.length
  await fill('currentPassword', credentials.currentPassword)
  await fill('newPassword', credentials.newPassword)
  await click('비밀번호 변경')
  assert.equal(changes, 1)
  assert.deepEqual(requests.slice(beforeChange).filter(path => path.startsWith('/api/auth/')),
    ['/api/auth/owners/me/password', '/api/auth/refresh', '/api/auth/me'])
  assert.match(target.textContent, /비밀번호를 변경했습니다/)
  assert.equal(location.pathname, '/account/password')
  assert.ok(profile())
  assert.equal(target.querySelector('input[name="newPassword"]').value, '')

  await fill('currentPassword', credentials.currentPassword)
  await fill('newPassword', credentials.newPassword)
  await click('비밀번호 변경')
  assert.match(target.textContent, /현재 비밀번호가 일치하지 않습니다/)
  assert.doesNotMatch(target.textContent, /비밀번호를 변경했습니다/)
})

const passwordPath = '/api/auth/owners/me/password'
const refreshPath = '/api/auth/refresh'
const unauthorized = () => Response.json({ code: 'UNAUTHENTICATED', message: '로그인이 필요합니다.' }, { status: 401 })

async function submitPassword() {
  await fill('currentPassword', crypto.randomUUID())
  await fill('newPassword', crypto.randomUUID())
  await click('비밀번호 변경')
}

async function expectNotice(pattern) {
  const deadline = Date.now() + 3500
  while (!pattern.test(target.textContent) && Date.now() < deadline) {
    await act(async () => { await new Promise(resolve => setTimeout(resolve, 20)) })
  }
  assert.match(target.textContent, pattern)
}

for (const recovered of [true, false]) {
  test(`비밀번호 변경이 401이면 인증만 갱신한다 (갱신 성공: ${recovered})`, { timeout: 5000 }, async context => {
    const { requests } = await renderAccount(context, { pathname: '/account/password',
      handle: unauthorized, refreshSession: token => recovered ? token() : unauthorized(),
    })
    const before = requests.length
    await submitPassword()
    await expectNotice(recovered ? /로그인 상태를 갱신했습니다/ : /다시 로그인해 주세요/)
    assert.deepEqual(requests.slice(before).filter(path => path.startsWith('/api/auth/')), [passwordPath, refreshPath])
    assert.equal(location.pathname, recovered ? '/account/password' : '/login')
  })
}

for (const { label, confirmed, applied, recovered } of [
  { label: '변경 확정 후 갱신 재시도 성공', confirmed: true, applied: true, recovered: true },
  { label: '변경 확정 후 갱신 거절', confirmed: true, applied: true, recovered: false },
  { label: '변경 적용 전 응답 유실', confirmed: false, applied: false, recovered: true },
  { label: '변경 적용 후 응답 유실', confirmed: false, applied: true, recovered: true },
  { label: '응답 유실 후 갱신 거절', confirmed: false, applied: true, recovered: false },
]) {
  test(label, { timeout: 5000 }, async context => {
    let refreshes = 0
    const { requests } = await renderAccount(context, { pathname: '/account/password',
      refreshSession(token) {
        if (!recovered) return unauthorized()
        if (++refreshes === 1 && confirmed) throw new TypeError('Failed to fetch')
        return token()
      },
      handle(_url, _options, _body, _setName, replaceSession) {
        if (applied) replaceSession()
        if (confirmed) return noContent()
        throw new TypeError('Failed to fetch')
      },
    })
    const before = requests.length
    await submitPassword()
    if (!confirmed || recovered) {
      await expectNotice(confirmed ? /비밀번호를 변경했습니다.*로그인 상태를 다시 확인/
        : /비밀번호 변경 여부를 확인하지 못했습니다/)
      await click('다시 확인')
    }
    const expectedNotice = confirmed
      ? recovered ? /비밀번호를 변경했습니다.*다른 기기/ : /비밀번호를 변경했습니다.*새 비밀번호로 다시 로그인/
      : recovered ? /비밀번호 변경 여부를 확인하지 못했습니다/ : /비밀번호 변경 여부를 확인하지 못했습니다.*새 비밀번호로 먼저/
    await expectNotice(expectedNotice)
    if (recovered && !confirmed) {
      // 알림이 복구 화면과 비밀번호 폼에 모두 표시되므로 폼이 다시 열릴 때까지 기다린다.
      await expectNotice(/비밀번호 변경 여부를 확인하지 못했습니다.*비밀번호 변경.*새 비밀번호/)
    }
    if (!confirmed) assert.doesNotMatch(target.textContent, /비밀번호를 변경했습니다/)
    assert.equal(location.pathname, recovered ? '/account/password' : '/login')
    const authenticationRequests = requests.slice(before).filter(path => path.startsWith('/api/auth/'))
    assert.deepEqual(authenticationRequests, [passwordPath, refreshPath,
      ...(confirmed && recovered ? [refreshPath] : []), ...(recovered ? ['/api/auth/me'] : []),
    ])
  })
}

test('현재 비밀번호 오류가 나면 기존 로그인을 유지하고 새 쿠키를 갱신하지 않는다', async context => {
  const currentPassword = crypto.randomUUID()
  const { requests } = await renderAccount(context, { pathname: '/account/password', handle() {
    return Response.json({ code: 'CURRENT_PASSWORD_INVALID', message: '현재 비밀번호가 일치하지 않습니다.' }, { status: 400 })
  } })
  const beforeChange = requests.length
  await fill('currentPassword', currentPassword)
  await fill('newPassword', crypto.randomUUID())
  await click('비밀번호 변경')

  assert.deepEqual(requests.slice(beforeChange), ['/api/auth/owners/me/password'])
  assert.equal(location.pathname, '/account/password')
  assert.ok(profile())
  assert.match(target.querySelector('main').textContent, /현재 비밀번호가 일치하지 않습니다/)
})

test('소셜 점주의 비밀번호 변경 화면을 직접 열어도 변경 폼을 표시하지 않는다', async context => {
  await renderAccount(context, { canChangePassword: false, pathname: '/account/password' })
  assert.match(target.querySelector('main').textContent, /기존 소셜 로그인/)
  assert.equal(target.querySelector('input[name="currentPassword"]'), null)
})

test('헤더 계정 메뉴에서 기존 로그아웃 API를 호출하고 로그인 화면으로 이동한다', async context => {
  let calls = 0
  await renderAccount(context, { handle(url, options) {
    assert.equal(url, '/api/auth/logout')
    assert.equal(options.method, 'POST')
    assert.match(options.headers.Authorization, /^Bearer /)
    calls++
    return noContent()
  } })
  profile().open = true
  await click('로그아웃', profile())
  assert.equal(calls, 1)
  assert.equal(location.pathname, '/login')
  assert.match(target.textContent, /점주 로그인/)
  assert.equal(profile(), null)
})
