import assert from 'node:assert/strict'
import test, { after } from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'
import { dialogHarness } from './support/dialogs.js'
import { refundAttemptStorageKey } from '../src/pages/billing/refundAttemptStorage.js'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/billing' })
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: dom.window[name] })
}
const locks = { request: (_key, callback) => callback() }
Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { userAgent: window.navigator.userAgent, locks } })
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} close() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
const dialogs = await dialogHarness(vite, window)
const { useDialog } = await vite.ssrLoadModule('/src/components/ui/Dialogs.jsx')
const { BillingPage } = await vite.ssrLoadModule('/src/pages/billing/BillingPage.jsx')
const { ThemeToggle } = await vite.ssrLoadModule('/src/components/ui/ThemeToggle.jsx')
const { TextField } = await vite.ssrLoadModule('/src/components/forms/TextField.jsx')
const { signIn } = await vite.ssrLoadModule('/src/auth/session.js')
after(async () => { await vite.close(); window.close() })

const target = document.getElementById('root')
const button = name => [...target.querySelectorAll('button')].find(el => el.textContent === name)
// 결제 상세 위에 열린 안내·확인 창만 선택한다.
const modal = () => target.querySelector('dialog[open][aria-describedby]')
const press = (key, shiftKey = false) => act(async () => {
  document.activeElement.dispatchEvent(new window.KeyboardEvent('keydown', { key, shiftKey, bubbles: true, cancelable: true }))
})
const click = name => act(async () => button(name).click())

async function mount(t, content) {
  const root = createRoot(target)
  t.after(async () => { await act(async () => root.unmount()) })
  const render = child => act(async () => root.render(dialogs.wrap(child)))
  await render(content)
  return render
}

test('모드 전환과 저장소 차단 시에도 입력값과 레이블·오류 연결을 보존한다', async t => {
  await mount(t, React.createElement(React.Fragment, null, React.createElement(ThemeToggle),
    React.createElement(TextField, { label: '품목', id: 'item', error: '품목명 확인' })))
  const input = target.querySelector('input')
  input.value = '소금빵'
  const toggle = mode => act(async () => target.querySelector('[aria-label="' + mode + ' 모드"]').click())
  await toggle('다크')
  assert.equal(document.documentElement.dataset.theme, 'dark')
  assert.equal(localStorage.getItem('stockflow.theme'), 'dark')
  t.mock.method(window.Storage.prototype, 'setItem', () => { throw new Error('blocked') })
  await toggle('라이트')
  assert.equal(document.documentElement.dataset.theme, 'light')
  assert.equal(target.querySelector('label').control, input)
  assert.equal(input.value, '소금빵')
  assert.equal(document.getElementById(input.getAttribute('aria-describedby')).textContent, '품목명 확인')
})

test('안내와 확인을 한 건씩 처리하고 대상이 바뀌면 표시·대기 중인 요청을 모두 취소한다', async t => {
  const results = []
  function Probe({ scope }) {
    const dialog = useDialog(scope)
    return React.createElement('button', { onClick: () => {
      dialog.alert('첫 안내').then(result => results.push(result))
      dialog.confirm('두 번째').then(result => results.push(result))
      dialog.confirm('세 번째').then(result => results.push(result))
    } }, '시작')
  }
  const render = await mount(t, React.createElement(Probe, { scope: 1 }))
  button('시작').focus()
  await click('시작')
  assert.equal(document.querySelectorAll('dialog').length, 1)
  assert.match(modal().textContent, /첫 안내/)
  await press('Tab')
  assert.equal(document.activeElement, button('확인'))
  await press('Escape')
  assert.match(modal().textContent, /두 번째/)
  await dialogs.accept()
  await click('취소')
  assert.deepEqual(results, [undefined, true, false])
  assert.equal(document.activeElement, button('시작'))
  await click('시작')
  await dialogs.accept()
  await render(React.createElement(Probe, { scope: 2 }))
  assert.deepEqual(results.slice(3), [undefined, false, false])
  assert.equal(modal(), null)
})

const account = { accountId: 12, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
const storageKey = refundAttemptStorageKey(account.accountId, 45)
const ok = data => Response.json({ code: 'SUCCESS', data })

async function mountBilling(t, { saved, refund, failDetailRefresh, blockStorage, refundStatus, openDetail = true } = {}) {
  const requests = []
  const payment = { paymentId: 45, provider: 'KAKAOPAY', amount: 9900, status: 'APPROVED', refundStatus, refundable: !saved }
  localStorage.removeItem(storageKey)
  if (saved) localStorage.setItem(storageKey, JSON.stringify({ requestKey: saved, mode: 'recheck' }))
  t.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    if (url.endsWith('/login')) {
      const payload = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
      return ok({ accessToken: 'test.' + payload + '.test', expiresIn: 900 })
    }
    if (url === '/api/auth/me') return ok(account)
    if (url.startsWith('/api/payments?')) return ok({ items: [payment], totalElements: 1 })
    if (url === '/api/entitlements/current') return ok({ state: 'ACTIVE' })
    if (url === '/api/payments/45') {
      if (failDetailRefresh && requests.length) throw new Error('상세 조회 실패')
      return ok(payment)
    }
    if (url === '/api/payments/45/refunds' && options.method === 'POST') {
      requests.push(new Headers(options.headers).get('Idempotency-Key'))
      return refund ? refund() : ok({ status: 'SUCCEEDED' })
    }
    throw new Error(url)
  })
  await signIn('owner', {})
  const render = await mount(t, React.createElement(BillingPage, { account }))
  if (blockStorage) {
    const getItem = window.Storage.prototype.getItem
    t.mock.method(window.Storage.prototype, 'getItem', function (key) {
      if (key === storageKey) throw new Error('저장소 차단')
      return getItem.call(this, key)
    })
  }
  if (openDetail) await click('상세 보기')
  return { requests, render }
}

test('환불 완료는 결제 목록의 대표 상태로 표시하고 상세에서는 승인과 환불 상태를 각각 표시한다', async t => {
  await mountBilling(t, { refundStatus: 'SUCCEEDED', openDetail: false })
  const status = target.querySelector('.billing-status')
  assert.deepEqual([...status.querySelectorAll('span')].map(node => node.textContent), ['환불 완료'])

  await click('상세 보기')
  const detail = target.querySelector('dialog.detail-dialog[open]')
  assert.match(detail.querySelector('.billing-receipt').textContent, /승인 완료/)
  assert.match(detail.textContent, /환불 상태환불 완료/)
})

test('신규 환불은 취소에 포커스를 두고 Tab을 순환하며 취소와 Esc에서 키와 요청을 만들지 않는다', async t => {
  const { requests } = await mountBilling(t)
  const trigger = button('전액 환불 요청')
  trigger.focus()
  await click('전액 환불 요청')
  assert.equal(document.activeElement, button('취소'))
  assert.equal(document.getElementById(modal().getAttribute('aria-labelledby')).textContent, '전액 환불 확인')
  const description = document.getElementById(modal().getAttribute('aria-describedby')).textContent
  assert.match(description, /테스트 결제사의 환불 요청/)
  assert.match(description, /#45 · 카카오페이 · 9,900원/)
  await press('Tab', true)
  assert.equal(document.activeElement, button('확인'))
  await press('Tab')
  assert.equal(document.activeElement, button('취소'))
  await press('Escape')
  assert.equal(document.activeElement, trigger)
  await click('전액 환불 요청')
  await click('취소')
  assert.equal(document.activeElement, trigger)
  assert.equal(localStorage.getItem(storageKey), null)
  assert.deepEqual(requests, [])
})

test('결제 상세는 저장소가 차단돼도 표시하고 미확정 요청을 확인하기 전에는 환불을 막는다', async t => {
  const { requests } = await mountBilling(t, { blockStorage: true })
  const detail = target.querySelector('dialog.detail-dialog[open]')
  assert.match(detail.textContent, /카카오페이 · #45/)
  assert.match(detail.textContent, /저장소를 사용할 수 없어/)
  assert.equal(button('전액 환불 요청'), undefined)
  assert.equal(button('같은 환불 결과 다시 확인'), undefined)
  assert.deepEqual(requests, [])
})

test('결제 상세의 환불 오류는 문의용 상세를 열었을 때 전체 추적 ID를 표시한다', async t => {
  const traceId = '00-fedcba9876543210fedcba9876543210-fedcba9876543210-01'
  const message = '환불 결과를 확인하지 못했습니다. 같은 요청으로 다시 확인해 주세요.'
  await mountBilling(t, {
    refund: () => Response.json({ code: 'PAYMENT_RESULT_UNCONFIRMED', message, traceId }, { status: 409 }),
  })
  await click('전액 환불 요청')
  await dialogs.accept()
  const detail = target.querySelector('dialog.detail-dialog[open]')
  assert.ok([...detail.querySelectorAll('[role="alert"]')].some(alert => alert.textContent === message))
  assert.ok(![...detail.querySelectorAll('[role="alert"]')].some(alert => alert.textContent.includes(traceId)))
  const disclosure = detail.querySelector('details')
  assert.equal(disclosure.open, false)
  const summary = disclosure.querySelector('summary')
  assert.equal(summary.textContent, '문의용 상세')
  summary.focus()
  assert.equal(document.activeElement, summary)
  await act(async () => summary.click())
  assert.equal(disclosure.open, true)
  assert.equal(disclosure.querySelector('code').textContent, traceId)
})

test('환불이 확정된 뒤 상세 재조회가 실패해도 완료 배지를 유지하고 신규 환불을 막는다', async t => {
  const { requests } = await mountBilling(t, { failDetailRefresh: true })
  await click('전액 환불 요청')
  await dialogs.accept()
  const detail = target.querySelector('dialog.detail-dialog[open]')
  assert.match(detail.textContent, /최신 상태를 불러오지 못했습니다/)
  assert.match(detail.textContent, /환불 완료/)
  assert.match(target.querySelector('tbody').textContent, /환불 완료/)
  assert.equal(button('전액 환불 요청'), undefined)
  assert.equal(localStorage.getItem(storageKey), null)
  assert.equal(requests.length, 1)
})

test('환불 대기·전송 중 연속 클릭을 막고 미확정 결과는 같은 키로 추가 확인창 없이 조회한다', async t => {
  const waiting = Promise.withResolvers()
  const { requests } = await mountBilling(t, { refund: () => requests.length === 1 ? waiting.promise : ok({ status: 'SUCCEEDED' }) })
  const trigger = button('전액 환불 요청')
  await act(async () => { trigger.click(); trigger.click() })
  assert.equal(localStorage.getItem(storageKey), null)
  const accept = button('확인')
  await act(async () => { accept.click(); accept.click() })
  assert.equal(modal(), null)
  assert.ok(trigger.disabled)
  await act(async () => trigger.click())
  const key = JSON.parse(localStorage.getItem(storageKey)).requestKey
  assert.ok(key)
  assert.deepEqual(requests, [key])
  await act(async () => waiting.resolve(Response.json({ code: 'PAYMENT_RESULT_UNCONFIRMED', message: '미확정' }, { status: 409 })))
  await click('같은 환불 결과 다시 확인')
  assert.equal(modal(), null)
  assert.deepEqual(requests, [key, key])
  assert.equal(localStorage.getItem(storageKey), null)
})

test('다른 탭에서 저장된 재확인 키를 제거하면 새 환불을 시작하지 않는다', async t => {
  const { requests } = await mountBilling(t, { saved: 'existing-key' })
  localStorage.removeItem(storageKey)
  await click('같은 환불 결과 다시 확인')
  assert.equal(modal(), null)
  assert.equal(localStorage.getItem(storageKey), null)
  assert.deepEqual(requests, [])
  assert.match(target.textContent, /새 환불 요청은 보내지 않았습니다/)
})

test('확인 후 웹 잠금을 기다리는 사이 결제 화면을 떠나면 키 생성과 전송을 중단한다', async t => {
  const { requests, render } = await mountBilling(t)
  const wait = Promise.withResolvers()
  t.mock.method(locks, 'request', (_name, callback) => wait.promise.then(callback))
  await click('전액 환불 요청')
  await dialogs.accept()
  await render(null)
  await act(async () => wait.resolve())
  assert.equal(localStorage.getItem(storageKey), null)
  assert.deepEqual(requests, [])
})
