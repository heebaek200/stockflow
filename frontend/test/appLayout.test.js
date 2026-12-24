import assert from 'node:assert/strict'
import test from 'node:test'
import React from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

globalThis.window = { addEventListener() {} }
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }

const vite = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
const { AppLayout } = await vite.ssrLoadModule('/src/components/layout/AppLayout.jsx')
const { AccessErrorPage } = await vite.ssrLoadModule('/src/pages/AccessErrorPage.jsx')

function renderLayout(props) {
  return JSDOM.fragment(renderToStaticMarkup(React.createElement(AppLayout, props)))
}

test('점포 선택 전에는 점주의 계정 메뉴를 제공하고 점포 번호가 필요한 업무는 보이지 않는다', () => {
  const root = renderLayout({ path: '/stores', account: { role: 'OWNER' } })
  assert.equal(root.querySelector('aside [aria-current]')?.getAttribute('href'), '/stores')
  assert.ok(root.querySelector('header nav a[href="/owner-posts"]'))
  assert.ok(root.querySelector('header nav a[href="/billing"]'))
  assert.equal(root.querySelector('a[href^="/stores/"]'), null)
  assert.equal(root.querySelector('header nav a[href="/stores"]'), null)
})

test('점주·인수인계 글 하위 화면과 결제사 반환 경로에서도 원래 업무 메뉴를 표시한다', () => {
  const id = '9223372036854775807'
  for (const [path, destination] of [
    ['/owner-posts/42/edit', '/owner-posts'],
    ['/owner-posts/new', '/owner-posts'],
    ['/billing/return/kakaopay/45/result', '/billing'],
    [`/stores/${id}/handover-posts/15`, `/stores/${id}/handover-posts`],
  ]) {
    const store = path.startsWith('/stores/') ? { id, name: '성수점' } : undefined
    const root = renderLayout({ account: { role: 'OWNER' }, store, path })
    const links = root.querySelectorAll('aside a[aria-current="page"]')
    assert.deepEqual(Array.from(links, link => link.getAttribute('href')), [destination])
  }
})

test('점원 재고 업무와 인수인계 하위 화면은 배정 점포의 해당 메뉴만 활성화한다', () => {
  const storeId = '9223372036854775807'
  const account = { role: 'STAFF', entitlementActive: true, staffContext: { storeId, storeName: '성수점' } }
  for (const screen of ['work', 'receipts', 'sales', 'issues', 'stocktakes',
    'handover-posts', 'handover-posts/new', 'handover-posts/42', 'handover-posts/42/edit']) {
    const path = `/stores/${storeId}/${screen}`
    const root = renderLayout({ path, account, storeId })
    const links = root.querySelectorAll('aside a[aria-current="page"]')
    assert.deepEqual(Array.from(links, link => link.getAttribute('href')), [`/stores/${storeId}/${screen.split('/')[0]}`], path)
  }
})

test('점포의 발주 추천과 추천 이력은 각각 해당 메뉴만 활성화한다', () => {
  const store = { id: '9007199254740993', name: '성수점' }
  const base = `/stores/${store.id}/recommendations`
  for (const [path, title] of [[base, '발주 추천'], [base + '/history', '추천 이력']]) {
    const root = renderLayout({ path, store, account: { role: 'OWNER' } })
    const links = root.querySelectorAll('aside a[aria-current="page"]')
    assert.deepEqual(Array.from(links, link => [link.getAttribute('href'), link.textContent]), [[path, title]])
    assert.equal(root.querySelectorAll('aside a[href^="' + base + '"]').length, 2)
  }
})

test('점원은 배정 점포의 재고 업무만 바로 열고 대시보드는 권한이 있을 때만 표시한다', () => {
  for (const canViewDashboard of [false, true]) {
    const root = renderLayout({
      account: { role: 'STAFF', entitlementActive: true, staffContext: { storeId: 21, storeName: '성수점', canViewDashboard } },
      path: '/stores/21/issues', storeId: '21',
    })
    const links = [...root.querySelectorAll('aside nav a')].map(link => link.getAttribute('href'))
    assert.deepEqual(links, ['work', ...(canViewDashboard ? ['dashboard'] : []), 'items', 'handover-posts',
      'receipts', 'sales', 'issues', 'stocktakes'].map(screen => '/stores/21/' + screen))
    assert.equal(root.querySelector('aside [aria-current]')?.textContent, '출고')
    assert.equal(root.querySelector('a[href="/stores"],a[href="/owner-posts"],a[href="/billing"]'), null)
  }
})

test('접근 안내는 원인과 역할에 따라 복귀 경로를 구분한다', () => {
  for (const [code, role, title, href] of [
    ['ENTITLEMENT_REQUIRED', 'OWNER', '이용권 확인 필요', '/billing'],
    ['ENTITLEMENT_REQUIRED', 'STAFF', '이용권 확인 필요', '/account'],
    ['ACCESS_DENIED', 'STAFF', '권한 없음', '/account'],
    ['RESOURCE_NOT_FOUND', 'OWNER', '화면을 찾을 수 없음', '/account'],
    ['RESOURCE_NOT_FOUND', null, '화면을 찾을 수 없음', '/login'],
  ]) {
    const props = { error: { code }, account: role && { role } }
    const element = JSDOM.fragment(renderToStaticMarkup(React.createElement(AccessErrorPage, props)))
    assert.equal(element.querySelector('h1').textContent, title)
    const notice = element.querySelector('[role="alert"], [role="status"]')
    assert.ok(notice.textContent)
    assert.equal(element.querySelector('a').getAttribute('href'), href)
  }
})

test('이용권이 유효하지 않은 점원에게 점주 확인 안내를 표시한다', () => {
  const element = JSDOM.fragment(renderToStaticMarkup(React.createElement(AccessErrorPage, {
    error: { code: 'ENTITLEMENT_REQUIRED' },
    account: { role: 'STAFF', entitlementActive: false, staffContext: { storeId: 21 } },
  })))
  assert.match(element.textContent, /소속 점포에 유효한 이용권이 없어/)
  assert.match(element.textContent, /이용권 만료 또는 결제 상태를 점주에게 확인해 달라고 요청해 주세요/)
  assert.equal(element.querySelector('a').getAttribute('href'), '/account')
})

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
