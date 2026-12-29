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

async function mountApprovalRecovery(context, {
  listedAfterFailure = [],
  approvalFailureStatus = 500,
  approvalFailureCode = 'INTERNAL_ERROR',
  failFallbackList = false,
  failFallbackDetail = false,
  failPostApprovalRefresh = false,
} = {}) {
  const account = { accountId: 1, role: 'OWNER' }
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  const requests = []
  const pending = { paymentId: 45, provider: 'KAKAOPAY', amount: 9900, status: 'PENDING', refundable: false }
  let serverPayment = pending
  let listReads = 0
  let entitlementReads = 0
  let detailReads = 0
  let approvalCalls = 0
  sessionStorage.setItem('stockflow.billing.payment.45', JSON.stringify({ provider: 'KAKAOPAY', providerPaymentId: 'pg-45' }))
  history.replaceState({}, '', '/billing/return?paymentId=pg-45')
  context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    const method = options.method ?? 'GET'
    requests.push({ url, method })
    if (url === '/api/auth/owners/login') return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
    if (url === '/api/auth/me') return Response.json({ data: account })
    if (url.startsWith('/api/payments?')) {
      listReads++
      if (failFallbackList && listReads > 1) {
        return Response.json({ code: 'INTERNAL_ERROR', message: '목록 재조회 실패', errors: [], traceId: 'qa-fallback-list' }, { status: 500 })
      }
      if (failPostApprovalRefresh && approvalCalls > 1 && listReads > 2) {
        return Response.json({ code: 'INTERNAL_ERROR', message: '목록 재조회 실패', errors: [], traceId: 'qa-followup-list' }, { status: 500 })
      }
      const items = listReads === 1 ? [] : approvalCalls > 1 ? [serverPayment] : listedAfterFailure
      return Response.json({ data: { items, page: 0, size: 20, totalElements: items.length } })
    }
    if (url === '/api/entitlements/current') {
      entitlementReads++
      if (failPostApprovalRefresh && approvalCalls > 1 && entitlementReads > 2) {
        return Response.json({ code: 'INTERNAL_ERROR', message: '이용권 재조회 실패', errors: [], traceId: 'qa-followup-entitlement' }, { status: 500 })
      }
      return Response.json({ data: { state: 'ACTIVE' } })
    }
    if (url === '/api/payments/45' && method === 'GET') {
      detailReads++
      if (failFallbackDetail && detailReads > 1) return Response.json({ code: 'INTERNAL_ERROR', message: '상세 조회 실패', errors: [] }, { status: 500 })
      return Response.json({ data: serverPayment })
    }
    if (url === '/api/payments/45/approve' && method === 'POST') {
      approvalCalls++
      if (approvalCalls === 1) return Response.json({ code: approvalFailureCode, message: '문의해주세요.', errors: [], traceId: 'qa-approval-trace' }, { status: approvalFailureStatus })
      serverPayment = { ...pending, status: 'APPROVED', refundable: true }
      return Response.json({ data: serverPayment })
    }
    throw new Error(`Unexpected request: ${method} ${url}`)
  })
  await signIn('owner', {})
  const root = createRoot(document.getElementById('root'))
  context.after(async () => { await act(async () => root.unmount()) })
  await act(async () => root.render(React.createElement(BillingPage, {
    account,
    returnParams: { outcome: 'result', provider: 'kakaopay', paymentId: '45' },
  })))
  return { requests, listReads: () => listReads, detailReads: () => detailReads, approvalCalls: () => approvalCalls }
}

const exactButton = text => [...document.querySelectorAll('button')].find(button => button.textContent.trim() === text)

test('승인 확인 500 뒤 목록에 남은 PENDING 결제를 표시하고 사용자가 누르기 전에는 재요청하지 않는다', async context => {
  const pending = { paymentId: 45, provider: 'KAKAOPAY', amount: 9900, status: 'PENDING', refundable: false }
  const state = await mountApprovalRecovery(context, { listedAfterFailure: [pending] })
  assert.equal(state.listReads(), 2)
  assert.equal(state.approvalCalls(), 1)
  assert.match(document.body.textContent, /문의해주세요\./)
  assert.match(document.body.textContent, /qa-approval-trace/)
  assert.match(document.body.textContent, /결제 결과를 확인 중입니다/)
  assert.ok(exactButton('같은 결제 결과 다시 확인'))

  await act(async () => exactButton('같은 결제 결과 다시 확인').click())
  assert.equal(state.approvalCalls(), 2)
  assert.equal(state.requests.filter(request => request.url === '/api/payments/45/approve').length, 2)
  assert.match(document.body.textContent, /서버에서 결제 승인을 확인했습니다\./)
})

test('승인 확인 500 뒤 목록에 결제가 없으면 상세를 조회해 PENDING 재확인 경로를 표시한다', async context => {
  const state = await mountApprovalRecovery(context)
  assert.equal(state.listReads(), 2)
  assert.equal(state.detailReads(), 2)
  assert.equal(state.approvalCalls(), 1)
  assert.match(document.body.textContent, /qa-approval-trace/)
  assert.match(document.body.textContent, /결제 결과를 확인 중입니다/)
  assert.ok(exactButton('같은 결제 결과 다시 확인'))
})

for (const status of ['APPROVED', 'FAILED']) {
  test(`승인 확인 500 뒤 서버에서 ${status}를 확인하면 확정 상태를 표시한다`, async context => {
    const payment = { paymentId: 45, provider: 'KAKAOPAY', amount: 9900, status, failureCode: status === 'FAILED' ? 'DECLINED' : undefined, refundable: false }
    await mountApprovalRecovery(context, { listedAfterFailure: [payment] })
    assert.match(document.body.textContent, /qa-approval-trace/)
    assert.match(document.body.textContent, new RegExp(`서버 결제 상태: ${status === 'APPROVED' ? '승인 완료' : '실패'}`))
    assert.equal(exactButton('같은 결제 결과 다시 확인'), undefined)
  })
}

test('승인 확인 500 뒤 목록과 상세 재조회가 실패해도 최초 오류·추적 ID와 수동 새로고침을 유지한다', async context => {
  const state = await mountApprovalRecovery(context, { failFallbackDetail: true })
  assert.equal(state.listReads(), 2)
  assert.equal(state.detailReads(), 2)
  assert.match(document.body.textContent, /문의해주세요\./)
  assert.match(document.body.textContent, /qa-approval-trace/)
  assert.ok(exactButton('새로고침'))
  assert.equal(exactButton('같은 결제 결과 다시 확인'), undefined)
})

test('승인 확인 500 뒤 목록 조회 자체와 상세 조회가 모두 실패해도 최초 오류·추적 ID와 수동 새로고침을 유지한다', async context => {
  const state = await mountApprovalRecovery(context, { failFallbackList: true, failFallbackDetail: true })
  assert.equal(state.listReads(), 2)
  assert.equal(state.detailReads(), 2)
  assert.match(document.body.textContent, /문의해주세요\./)
  assert.match(document.body.textContent, /qa-approval-trace/)
  assert.ok(exactButton('새로고침'))
  assert.equal(exactButton('같은 결제 결과 다시 확인'), undefined)
})

test('기존 503 PAYMENT_RESULT_UNCONFIRMED 흐름은 유지되고 자동 승인 재요청을 하지 않는다', async context => {
  const pending = { paymentId: 45, provider: 'KAKAOPAY', amount: 9900, status: 'PENDING', refundable: false }
  const state = await mountApprovalRecovery(context, {
    approvalFailureStatus: 503,
    approvalFailureCode: 'PAYMENT_RESULT_UNCONFIRMED',
    listedAfterFailure: [pending],
  })
  assert.equal(state.approvalCalls(), 1)
  assert.equal(state.listReads(), 2)
  assert.match(document.body.textContent, /결제 결과를 확인 중입니다/)
  assert.ok(exactButton('같은 결제 결과 다시 확인'))
})

test('재확인에서 승인 완료 뒤 목록·이용권 갱신이 실패해도 확정 결제 상세와 새로고침을 유지한다', async context => {
  const pending = { paymentId: 45, provider: 'KAKAOPAY', amount: 9900, status: 'PENDING', refundable: false }
  const state = await mountApprovalRecovery(context, { listedAfterFailure: [pending], failPostApprovalRefresh: true })
  assert.ok(exactButton('같은 결제 결과 다시 확인'))

  await act(async () => exactButton('같은 결제 결과 다시 확인').click())
  const detail = document.querySelector('dialog.detail-dialog[open]')
  assert.ok(detail)
  assert.match(detail.querySelector('.billing-receipt').textContent, /승인 완료/)
  assert.match(detail.textContent, /qa-followup-list/)
  assert.match(detail.textContent, /결제 상태는 서버에서 확인했습니다\. 결제 내역을 새로고침해 주세요\./)
  assert.equal(exactButton('같은 결제 결과 다시 확인'), undefined)
  assert.ok(exactButton('새로고침'))
  assert.equal(state.approvalCalls(), 2)
})
