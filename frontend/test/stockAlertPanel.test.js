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
      return Response.json({
        status: 500, code: 'INTERNAL_ERROR', message: '조회 실패', data: null, errors: [], traceId: 'test',
      }, { status: 500 })
    }
    if (options.method === 'PUT') return Response.json({
      status: 400, code: 'VALIDATION_FAILED', message: '입력 오류', data: null,
      errors: [{ field: 'dailySendAt', message: '시각 오류' }], traceId: 'test',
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

for (const code of ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED']) {
  test(`알림 설정 저장이 ${code}로 거절되면 입력을 보존하고 추가 편집을 막는다`, async context => {
    let writes = 0
    const render = await mount(context, options => {
      if (options.method === 'PUT') {
        writes++
        return Response.json({ code, message: '저장 권한이 없습니다.', traceId: 'qa-trace-id' }, { status: 403 })
      }
      return Response.json({ data: { headerEnabled: true, emailEnabled: true, dailySendAt: '09:00' } })
    })
    await render(1)
    await act(async () => find('[name=emailEnabled]').click())
    await act(async () => find('button').click())

    assert.match(document.body.textContent, code === 'ENTITLEMENT_REQUIRED' ? /이용권 상태를 확인할 수 없어/ : /권한이 없습니다/)
    assert.equal(find('a[href="/billing"]')?.textContent, code === 'ENTITLEMENT_REQUIRED' ? '결제·환불로 이동' : undefined)
    assert.match(document.body.textContent, /qa-trace-id/)
    assert.equal(find('[name=emailEnabled]').checked, false)
    assert.ok(find('fieldset').disabled)
    assert.equal(find('button'), null)
    await act(async () => find('form').requestSubmit())
    assert.equal(writes, 1)
  })
}

test('이미 만료된 상태로 재고 알림 화면에 진입하면 재결제 안내와 링크가 보인다', async context => {
  const render = await mount(context, () => Response.json({ data: { headerEnabled: true, emailEnabled: true, dailySendAt: '09:00' } }))
  await render(1, 'INACTIVE')
  assert.match(document.body.textContent, /이용권이 만료되어/)
  assert.equal(find('a[href="/billing"]')?.textContent, '결제·환불로 이동')
  assert.ok(find('fieldset').disabled)
  assert.equal(find('button'), null)
})

test('알림 설정 폼을 빠르게 두 번 제출해도 PUT 요청을 한 번만 보낸다', async context => {
  const pending = Promise.withResolvers()
  let writes = 0
  const render = await mount(context, options => {
    if (options.method === 'PUT') {
      writes++
      return pending.promise
    }
    return Response.json({ data: { headerEnabled: true, emailEnabled: false, dailySendAt: '09:00' } })
  })
  await render(1)
  await act(async () => {
    find('form').requestSubmit()
    find('form').requestSubmit()
  })
  assert.equal(writes, 1)
  assert.ok(find('button').disabled)
  await act(async () => pending.resolve(Response.json({
    data: { headerEnabled: true, emailEnabled: false, dailySendAt: '09:00' },
  })))
})

test('화면에 머무는 중 이용권이 만료 상태로 바뀌면 변경 중인 값의 저장을 막는다', async context => {
  let writes = 0
  const render = await mount(context, options => {
    if (options.method === 'PUT') writes++
    return Response.json({ data: { headerEnabled: true, emailEnabled: true, dailySendAt: '09:00' } })
  })
  await render(1, 'ACTIVE')
  await act(async () => find('[name=emailEnabled]').click())
  await render(1, 'INACTIVE')

  assert.ok(find('fieldset').disabled)
  assert.equal(find('button'), null)
  assert.equal(find('[name=emailEnabled]').checked, false)
  await act(async () => find('form').requestSubmit())
  assert.equal(writes, 0)
})
