import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const { window } = new JSDOM('<div id="root"></div>', { url: 'https://localhost/login' })
for (const name of ['window', 'document', 'history', 'localStorage', 'sessionStorage', 'FormData']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? window : window[name] })
}
Object.defineProperty(globalThis, 'location', {
  configurable: true,
  value: {
    get pathname() { return window.location.pathname },
    get search() { return window.location.search },
    assign() {},
  },
})
let lock = Promise.resolve()
Object.defineProperty(globalThis, 'navigator', {
  configurable: true,
  value: { userAgent: window.navigator.userAgent, locks: { request(_name, callback) {
    const result = lock.then(callback)
    lock = result.catch(() => {})
    return result
  } } },
})
globalThis.BroadcastChannel = class { addEventListener() {} removeEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true

const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, ws: false }, appType: 'custom' })
test.after(async () => { await vite.close(); window.close() })
const { App } = await vite.ssrLoadModule('/src/app/App.jsx')
const { initializeSocialAuth } = await vite.ssrLoadModule('/src/auth/session.js')
const target = document.getElementById('root')

async function renderLogin(context, { social = false } = {}) {
  history.replaceState(null, '', '/login')
  localStorage.clear()
  sessionStorage.clear()
  if (social) {
    const id = crypto.randomUUID()
    sessionStorage.setItem('stockflow.auth.social', id)
    localStorage.setItem('stockflow.auth.state', JSON.stringify({
      generation: crypto.randomUUID(), version: -1, status: 'social', uncertain: true,
      social: { id, phase: 'email', expiresAt: Date.now() + 60_000 },
    }))
  }
  await initializeSocialAuth()
  const root = createRoot(target)
  context.after(() => act(async () => root.unmount()))
  await act(async () => root.render(React.createElement(App)))
}

async function clickButton(label) {
  const button = [...target.querySelectorAll('button')].find(button => button.textContent === label)
  assert.ok(button, label)
  await act(async () => button.click())
}

async function fillInput(name, value) {
  const input = target.querySelector(`input[name="${name}"]`)
  assert.ok(input, name)
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(input, value)
    input.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
}

function apiError(status, code, traceId) {
  return Response.json({ status, code, message: '요청을 처리하지 못했습니다.', data: null, errors: [], traceId }, { status })
}

async function assertTraceDetails(traceId) {
  const details = [...target.querySelectorAll('details')].filter(node => node.querySelector('summary')?.textContent === '문의용 상세')
  assert.equal(details.length, traceId ? 1 : 0)
  if (!traceId) return
  const [detail] = details
  assert.equal(detail.open, false)
  await act(async () => detail.querySelector('summary').click())
  assert.equal(detail.open, true)
  assert.equal(detail.querySelector('code').textContent, traceId)
}

for (const [role, traceId] of [['점주', 'trace-owner-login-500'], ['점원', 'trace-staff-login-500'], ['점주', undefined]]) {
  test(`${role} 로그인 ${traceId ? '서버 오류의 추적 ID를 복구 안내에 표시한다' : '네트워크 오류에는 문의용 상세가 없다'}`, async context => {
    const staff = role === '점원'
    const loginPath = `/api/auth/${staff ? 'staff' : 'owners'}/login`
    const requests = []
    context.mock.method(globalThis, 'fetch', async url => {
      requests.push(url)
      if (url === loginPath && !traceId) throw new TypeError('network unavailable')
      if (url === loginPath) return apiError(500, 'INTERNAL_ERROR', traceId)
      throw new Error(`Unexpected request ${url}`)
    })
    await renderLogin(context)
    await clickButton(role)
    await fillInput(staff ? 'loginId' : 'email', staff ? 'staff-user' : 'owner@example.test')
    await fillInput('password', 'test-password')
    await clickButton('로그인')

    assert.deepEqual(requests, [loginPath])
    assert.match(target.textContent, /인증 상태를 다시 확인해 주세요/)
    await assertTraceDetails(traceId)
  })
}

for (const [status, traceId] of [[401, 'trace-complete-401'], [500, 'trace-complete-500'], [401, undefined], [500, undefined]]) {
  test(`소셜 가입 완료 ${status} 응답에 추적 ID가 ${traceId ? '있으면 최종 안내에 표시한다' : '없으면 문의용 상세를 생략한다'}`, async context => {
    const requests = []
    const verificationPath = '/api/auth/owners/email-verifications'
    const completePath = '/api/auth/social/complete'
    const refreshPath = '/api/auth/refresh'
    context.mock.method(globalThis, 'fetch', async url => {
      requests.push(url)
      if (url === verificationPath) return Response.json({ data: { verificationId: 'email-check' } })
      if (url === `${verificationPath}/email-check/confirm`) return Response.json({ data: { verificationToken: 'proof' } })
      if (url === completePath) return apiError(status, status === 401 ? 'UNAUTHENTICATED' : 'INTERNAL_ERROR', traceId)
      if (url === refreshPath) return apiError(401, 'UNAUTHENTICATED', 'trace-refresh-401')
      throw new Error(`Unexpected request ${url}`)
    })
    await renderLogin(context, { social: true })
    await fillInput('email', 'owner@example.test')
    await clickButton('확인 코드 받기')
    await fillInput('code', '123456')
    await clickButton('코드 확인')
    await clickButton('소셜 가입 완료')

    assert.deepEqual(requests, [verificationPath, `${verificationPath}/email-check/confirm`, completePath,
      ...(status === 500 ? [refreshPath] : [])])
    assert.doesNotMatch(target.textContent, /가입 이메일 확인/)
    assert.match(target.textContent, status === 401 ? /소셜 인증 시간이 만료되었습니다/ : /가입 완료 응답을 확인하지 못해 로그인 상태를 확인했습니다/)
    await assertTraceDetails(traceId)

    if (status === 401) {
      await clickButton('중단하고 로그인 상태 복구')
      assert.equal(requests.at(-1), refreshPath)
      assert.match(target.textContent, /점주 로그인/)
    } else {
      const assign = context.mock.method(location, 'assign')
      await clickButton('Google 로그인')
      assert.equal(assign.mock.calls[0]?.arguments[0], '/api/auth/social/google/start')
      assert.match(target.textContent, /소셜 인증이 진행 중입니다/)
    }
    await assertTraceDetails(undefined)
  })
}
