import assert from 'node:assert/strict'
import test from 'node:test'
import React from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'

globalThis.window = { addEventListener() {} }
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }

const vite = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
const { AppLayout } = await vite.ssrLoadModule('/src/components/layout/AppLayout.jsx')

test('staff menus use the assigned store when a different store URL is denied', () => {
  const html = renderToStaticMarkup(React.createElement(AppLayout, {
    account: { role: 'STAFF', entitlementActive: true, staffContext: { storeId: 7, canViewDashboard: true } },
    path: '/stores/8/dashboard',
    storeId: '8',
    children: React.createElement('p', null, '접근 권한이 없습니다.'),
  }))

  assert.match(html, /접근 권한이 없습니다\./)
  assert.match(html, /href="\/stores\/7\/work"/)
  assert.match(html, /href="\/stores\/7\/dashboard"/)
  assert.doesNotMatch(html, /href="\/stores\/8\/(?:work|dashboard)"/)
})

test('staff without an assigned store does not get a store menu from a requested URL', () => {
  const html = renderToStaticMarkup(React.createElement(AppLayout, {
    account: { role: 'STAFF', entitlementActive: true },
    path: '/stores/8/work',
    storeId: '8',
    children: React.createElement('p', null, '접근 권한이 없습니다.'),
  }))

  assert.match(html, /접근 권한이 없습니다\./)
  assert.doesNotMatch(html, /aria-label="점포 메뉴"/)
  assert.doesNotMatch(html, /aria-label="모바일 점포 메뉴"/)
  assert.doesNotMatch(html, /href="\/stores\/8\//)
})

test.after(async () => { await vite.close() })
