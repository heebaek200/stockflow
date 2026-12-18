import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores/21/onboarding' })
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
const vite = await createServer({ server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom' })
test.after(async () => { await vite.close(); window.close() })
const [{ StoreOnboardingGuidePage }, { signIn }] = await Promise.all([
  vite.ssrLoadModule('/src/pages/stores/StoreOnboardingGuidePage.jsx'),
  vite.ssrLoadModule('/src/auth/session.js'),
])

const mountPoint = document.getElementById('root')
const account = { role: 'OWNER', ownerContext: { entitlementState: 'NOT_PURCHASED' } }
const onboardingSteps = [
  { stepCode: 'STORE_REGISTRATION', completedAt: null },
  { stepCode: 'ITEM_SETUP', completedAt: null },
  { stepCode: 'INITIAL_STOCK', completedAt: null },
  { stepCode: 'REORDER_SETTINGS', completedAt: null },
  { stepCode: 'ALERT_SETTINGS', completedAt: null },
]

test('첫 설정에서 알림 설정 경로를 열고 완료 확인을 저장한 뒤 재조회한다', async context => {
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  let steps = onboardingSteps
  const requests = []
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/owners/login') {
      return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
    }
    if (url === '/api/auth/me') return Response.json({ data: { accountId: 1, role: 'OWNER' } })
    requests.push({ url, method: options.method })
    if (options.method === 'PUT' && url.endsWith('/ALERT_SETTINGS/confirmation')) {
      steps = steps.map(step => step.stepCode === 'ALERT_SETTINGS'
        ? { ...step, completedAt: '2026-12-16T01:00:00Z' }
        : step)
    }
    return Response.json({ data: { steps } })
  })
  await signIn('owner', {})

  let root = createRoot(mountPoint)
  context.after(() => act(async () => root.unmount()))
  async function render() {
    await act(async () => root.render(React.createElement(StoreOnboardingGuidePage, { account, storeId: '21' })))
  }
  await render()

  const alertLink = [...mountPoint.querySelectorAll('a')].find(link => link.closest('li')?.textContent.includes('알림 기준 설정'))
  assert.equal(alertLink?.getAttribute('href'), '/stores/21/settings#stock-alerts')
  assert.match(alertLink.closest('li').textContent, /품목별 기준과 헤더·이메일 알림 시각을 설정합니다/)

  const confirmButton = [...mountPoint.querySelectorAll('button')].find(button => button.textContent.includes('설정 확인 완료')
    && button.closest('li')?.textContent.includes('알림 기준 설정'))
  assert.ok(confirmButton)
  await act(async () => confirmButton.click())
  const updatedAlert = [...mountPoint.querySelectorAll('li')].find(step => step.textContent.includes('알림 기준 설정'))
  assert.match(updatedAlert.textContent, /완료/)
  assert.equal(requests.filter(request => request.method === 'PUT').length, 1)

  await act(async () => root.unmount())
  root = createRoot(mountPoint)
  await render()
  const completedAlert = [...mountPoint.querySelectorAll('li')].find(step => step.textContent.includes('알림 기준 설정'))
  assert.match(completedAlert.textContent, /완료/)
  assert.equal([...completedAlert.querySelectorAll('a')].some(link => link.textContent === '설정 열기'), false)
  assert.deepEqual(requests.map(request => request.method), ['GET', 'PUT', 'GET'])
})
