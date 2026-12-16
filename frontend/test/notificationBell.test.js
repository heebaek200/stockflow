import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores/21/dashboard' })
const { window } = dom
for (const name of ['window', 'document', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? window : window[name] })
}
Object.defineProperty(globalThis, 'navigator', {
  configurable: true,
  value: { userAgent: window.navigator.userAgent, locks: { request: (_name, callback) => callback() } },
})
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
let assignedPath
globalThis.location = { assign: path => { assignedPath = path } }

const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom' })
test.after(async () => { await vite.close(); window.close() })
const [{ NotificationBell }, { signIn }] = await Promise.all([
  vite.ssrLoadModule('/src/components/layout/NotificationBell.jsx'),
  vite.ssrLoadModule('/src/auth/session.js'),
])
const find = selector => document.querySelector(selector)
async function waitFor(condition) {
  for (let attempt = 0; attempt < 50; attempt++) {
    if (condition()) return
    await act(async () => { await new Promise(resolve => setTimeout(resolve, 10)) })
  }
  assert.ok(condition(), 'Expected UI state was not reached')
}

async function mount(context, respond) {
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/owners/login') return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
    if (url === '/api/auth/me') return Response.json({ data: { accountId: 1, role: 'OWNER' } })
    return respond(url, options)
  })
  await signIn('owner', {})
  const root = createRoot(find('#root'))
  context.after(() => act(async () => root.unmount()))
  await act(async () => root.render(React.createElement(NotificationBell, {
    account: { accountId: 1, role: 'OWNER', ownerContext: { activeStoreIds: [21] } },
  })))
}

const alertItem = { id: 8, type: 'STOCK_SHORTAGE', storeId: 21, itemId: 5,
  notifiedAt: '2026-12-16T08:00:00Z', readAt: null }

test('헤더 종이 미열람 수를 표시하고 알림을 읽음 처리해 관련 점포로 이동한다', async context => {
  let unreadCount = 1
  let readCalls = 0
  await mount(context, (url, options) => {
    if (url.startsWith('/api/notifications?')) return Response.json({ data: {
      items: [alertItem], page: 0, size: 10, totalElements: 1, unreadCount,
    } })
    if (url === '/api/notifications/8/read' && options.method === 'PATCH') {
      readCalls++
      unreadCount = 0
      return Response.json({ data: { unreadCount } })
    }
    assert.fail(`Unexpected request: ${url}`)
  })
  await waitFor(() => find('button[aria-label="알림, 미열람 1건"]'))
  assert.match(find('button[aria-label^="알림"]').textContent, /1/)
  await act(async () => find('button[aria-label^="알림"]').click())
  assert.match(document.body.textContent, /재고 부족/)
  assert.match(document.body.textContent, /점포 21 · 품목 5/)
  await act(async () => find('a[href="/stores/21/items"]').click())
  assert.equal(readCalls, 1)
  assert.equal(unreadCount, 0)
  assert.equal(assignedPath, '/stores/21/items')
  assert.match(find('button[aria-label^="알림"]').getAttribute('aria-label'), /0건/)
})

test('전체 읽음은 미열람 배지와 현재 페이지 알림 상태를 함께 갱신한다', async context => {
  let unreadCount = 2
  await mount(context, (url, options) => {
    if (url.startsWith('/api/notifications?')) return Response.json({ data: {
      items: [{ ...alertItem, id: 8 }, { ...alertItem, id: 9, type: 'ENTITLEMENT_EXPIRY', storeId: null, itemId: null }],
      page: 0, size: 10, totalElements: 2, unreadCount,
    } })
    if (url === '/api/notifications/read-all' && options.method === 'PATCH') {
      unreadCount = 0
      return Response.json({ data: { unreadCount } })
    }
    assert.fail(`Unexpected request: ${url}`)
  })
  await waitFor(() => find('button[aria-label="알림, 미열람 2건"]'))
  await act(async () => find('button[aria-label^="알림"]').click())
  await waitFor(() => [...document.querySelectorAll('button')].some(button => button.textContent === '전체 읽음'))
  const markAllButton = [...document.querySelectorAll('button')].find(button => button.textContent === '전체 읽음')
  assert.ok(markAllButton)
  await act(async () => markAllButton.click())
  assert.equal(unreadCount, 0)
  assert.match(document.body.textContent, /미열람 0건/)
  assert.equal(document.querySelectorAll('li button[aria-label$="읽음 처리"]').length, 0)
})
