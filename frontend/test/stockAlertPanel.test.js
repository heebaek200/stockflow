import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores/21/settings' })
const { window } = dom
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? window : window[name] })
}
Object.defineProperty(globalThis, 'navigator', {
  configurable: true,
  value: { userAgent: window.navigator.userAgent, locks: { request: (_name, callback) => callback() } },
})
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true

const { createRoot } = await import('react-dom/client')
const vite = await createServer({
  server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom',
})
test.after(async () => { await vite.close(); window.close() })
const { StockAlertPanel } = await vite.ssrLoadModule('/src/pages/stores/StockAlertPanel.jsx')
const { signIn } = await vite.ssrLoadModule('/src/auth/session.js')
const find = selector => document.querySelector(selector)

async function mount(context, respond) {
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/owners/login') {
      return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
    }
    if (url === '/api/auth/me') return Response.json({ data: { accountId: 1, role: 'OWNER' } })
    return respond(options)
  })
  await signIn('owner', {})
  const root = createRoot(find('#root'))
  context.after(() => act(async () => root.unmount()))
  return (key, entitlement = 'ACTIVE') => act(async () => {
    root.render(React.createElement(StockAlertPanel, { key, storeId: '21', entitlement }))
  })
}

test('첫 결제 전 헤더만 끄고 한국 시각을 저장하면 재진입 후에도 이메일과 시각이 유지된다', async context => {
  let data = { headerEnabled: true, emailEnabled: true, dailySendAt: '18:30' }
  const render = await mount(context, options => {
    if (options.method === 'PUT') data = JSON.parse(options.body)
    return Response.json({ data })
  })
  await render(1, 'NOT_PURCHASED')
  await act(async () => find('[name=headerEnabled]').click())
  const time = find('[name=dailySendAt]')
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(time, '09:00')
    time.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
  await act(async () => find('button').click())
  assert.deepEqual(data, { headerEnabled: false, emailEnabled: true, dailySendAt: '09:00' })
  assert.match(document.body.textContent, /저장했습니다/)
  await render(2, 'INACTIVE')
  assert.equal(find('[name=headerEnabled]').checked, false)
  assert.equal(find('[name=emailEnabled]').checked, true)
  assert.equal(find('[name=dailySendAt]').value, '09:00')
  assert.ok(find('fieldset').disabled)
  assert.equal(find('button'), null)
})

test('조회 재시도 후 저장에 실패해도 채널 선택을 유지하고 시각 필드에 오류를 연결한다', async context => {
  let first = true
  const render = await mount(context, options => {
    if (first) {
      first = false
      return Response.json({ message: '조회 실패' }, { status: 500 })
    }
    if (options.method === 'PUT') return Response.json({
      code: 'VALIDATION_FAILED', errors: [{ field: 'dailySendAt', message: '시각 오류' }],
    }, { status: 400 })
    return Response.json({ data: { headerEnabled: false, emailEnabled: true, dailySendAt: '00:00' } })
  })
  await render(1)
  assert.match(document.body.textContent, /조회 실패/)
  await act(async () => find('button').click())
  await act(async () => find('[name=emailEnabled]').click())
  await act(async () => find('button').click())
  assert.equal(find('[name=emailEnabled]').checked, false)
  const time = find('[name=dailySendAt]')
  assert.equal(time.value, '00:00')
  assert.equal(document.getElementById(time.getAttribute('aria-describedby')).textContent, '시각 오류')
})
