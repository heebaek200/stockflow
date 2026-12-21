import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/billing' })
dom.window.HTMLDialogElement.prototype.showModal ??= function () { this.open = true }
dom.window.HTMLDialogElement.prototype.close ??= function () { this.open = false }
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? dom.window : dom.window[name] })
}

Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { userAgent: dom.window.navigator.userAgent, locks: { request: (_name, callback) => callback() } } })
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
const { BillingPage } = await vite.ssrLoadModule('/src/pages/billing/BillingPage.jsx')
const { signIn } = await vite.ssrLoadModule('/src/auth/session.js')
test.after(async () => { await vite.close(); dom.window.close() })

for (const [total, expected] of [[0, '0 / 0'], [21, '1 / 2'], [429496741, '1 / 21474837'], [9223372036854775807n, '1 / 21474837']]) {
  test(`결제 ${total}건의 조회 가능한 전체 페이지 수를 표시한다`, async context => {
    const account = { accountId: 1, role: 'OWNER' }
    const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
    context.mock.method(globalThis, 'fetch', async url => {
      if (url === '/api/auth/owners/login') return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
      if (url === '/api/auth/me') return Response.json({ data: account })
      if (url.startsWith('/api/payments?')) return Response.json({
        data: { items: [], page: 0, size: 20, totalElements: JSON.rawJSON(String(total)) },
      })
      if (url === '/api/entitlements/current') return Response.json({ data: null })
      throw new Error(`Unexpected request: ${url}`)
    })
    await signIn('owner', {})
    const root = createRoot(document.getElementById('root'))
    try {
      await act(async () => root.render(React.createElement(BillingPage, { account })))
      assert.ok(document.body.textContent.includes(`${expected} 페이지`))
      assert.ok(document.body.textContent.includes(`총 ${total.toLocaleString('ko-KR')}건`))
    } finally {
      await act(async () => root.unmount())
    }
  })
}

test('이용권 조회 실패 후 재시도 중에는 이전 상태 대신 확인 중을 표시한다', async context => {
  const account = { accountId: 1, role: 'OWNER' }
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  let entitlementReads = 0
  let completeRetry
  context.mock.method(globalThis, 'fetch', async url => {
    if (url === '/api/auth/owners/login') return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
    if (url === '/api/auth/me') return Response.json({ data: account })
    if (url.startsWith('/api/payments?')) return Response.json({ data: { items: [], page: 0, size: 20, totalElements: 0 } })
    if (url === '/api/entitlements/current') {
      entitlementReads++
      if (entitlementReads === 1) {
        return Response.json({ data: { state: 'ACTIVE', finalExpiresAt: '2026-12-22T00:00:00Z' } })
      }
      if (entitlementReads === 2) {
        return Response.json({ code: 'INTERNAL_ERROR', message: '조회 실패' }, { status: 500 })
      }
      return new Promise(resolve => {
        completeRetry = () => resolve(Response.json({ data: { state: 'INACTIVE' } }))
      })
    }
    throw new Error(`Unexpected request: ${url}`)
  })

  await signIn('owner', {})
  const root = createRoot(document.getElementById('root'))
  const summary = () => document.querySelector('.billing-summary')
  const refresh = () => act(async () => document.querySelector('.billing-history button').click())
  try {
    await act(async () => root.render(React.createElement(BillingPage, { account })))
    assert.equal(summary().querySelector('.billing-value strong').textContent, '이용 중')

    await refresh()
    assert.match(summary().textContent, /이용권 정보를 불러오지 못했습니다/)
    await refresh()
    assert.equal(entitlementReads, 3)
    assert.match(summary().textContent, /이용권을 확인하는 중입니다/)
    assert.equal(summary().querySelector('.billing-value'), null)

    await act(async () => completeRetry())
    assert.equal(summary().querySelector('.billing-value strong').textContent, '만료')
  } finally {
    await act(async () => root.unmount())
  }
})

test('Strict Mode에서 취소된 결제 반환 조회를 다시 실행한다', async context => {
  const account = { accountId: 1, role: 'OWNER' }
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  let paymentReads = 0
  context.mock.method(globalThis, 'fetch', async url => {
    if (url === '/api/auth/owners/login') return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
    if (url === '/api/auth/me') return Response.json({ data: account })
    if (url.startsWith('/api/payments?')) return Response.json({ data: { items: [], page: 0, size: 20, totalElements: 0 } })
    if (url === '/api/entitlements/current') return Response.json({ data: null })
    if (url === '/api/payments/10') {
      paymentReads++
      return Response.json({ data: { paymentId: 10, provider: 'KAKAOPAY', status: 'APPROVED' } })
    }
    throw new Error(`Unexpected request: ${url}`)
  })
  await signIn('owner', {})
  history.replaceState({}, '', '/billing/return?paymentId=pg-10')
  const root = createRoot(document.getElementById('root'))
  try {
    await act(async () => root.render(React.createElement(React.StrictMode, null,
      React.createElement(BillingPage, {
        account,
        returnParams: { outcome: 'result', provider: 'kakaopay', paymentId: '10' },
      }),
    )))
    assert.match(document.body.textContent, /서버에 저장된 상태만 표시합니다/)
    assert.equal(paymentReads, 2)
    await act(async () => root.render(React.createElement(React.StrictMode, null,
      React.createElement(BillingPage, {
        account,
        returnParams: { outcome: 'result', provider: 'kakaopay', paymentId: '10' },
      }),
    )))
    assert.equal(paymentReads, 2)
  } finally {
    await act(async () => root.unmount())
  }
})

for (const total of [429496740, 429496741]) {
  test(`결제 ${total}건일 때 최대 페이지로 이동하면 전체 페이지 수와 버튼이 일치한다`, async context => {
    const account = { accountId: 1, role: 'OWNER' }
    const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
    const requests = []
    context.mock.method(globalThis, 'fetch', async url => {
      if (url === '/api/auth/owners/login') return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
      if (url === '/api/auth/me') return Response.json({ data: account })
      if (url.startsWith('/api/payments?')) {
        const page = Number(new URL(url, 'https://localhost').searchParams.get('page'))
        requests.push(page)
        // 첫 응답으로 최대 페이지 직전의 화면 상태를 만든다.
        return Response.json({ data: { items: [], page: page === 0 ? 21474835 : page, size: 20, totalElements: total } })
      }
      if (url === '/api/entitlements/current') return Response.json({ data: null })
      throw new Error(`Unexpected request: ${url}`)
    })
    await signIn('owner', {})
    const root = createRoot(document.getElementById('root'))
    try {
      await act(async () => root.render(React.createElement(BillingPage, { account })))
      const next = [...document.querySelectorAll('button')].find(button => button.textContent.trim() === '다음')
      assert.equal(next.disabled, false)
      await act(async () => next.click())
      assert.deepEqual(requests, [0, 21474836])
      assert.ok(document.body.textContent.includes('21474837 / 21474837 페이지'))
      assert.ok(document.body.textContent.includes(`총 ${total.toLocaleString('ko-KR')}건`))
      assert.equal(next.disabled, true)
    } finally {
      await act(async () => root.unmount())
    }
  })
}
