import { checkBoardBilling } from './boardBilling.mjs'
import { checkManagement } from './management.mjs'
import { checkPurchase } from './purchase.mjs'
import { checkStoreSelection } from './storeSelection.mjs'
import { checkInventory } from './inventory.mjs'
import { checkDashboard } from './dashboard.mjs'
import { checkItems } from './items.mjs'
import { checkStoreMenuContext } from './navigation.mjs'
import assert from 'node:assert/strict'
import { createRequire } from 'node:module'
import { join } from 'node:path'
import { preview } from 'vite'

const require = createRequire(import.meta.url)
const { chromium } = require(process.env.UI_TEST_PLAYWRIGHT_MODULE || 'playwright')
const owner = { accountId: 12, role: 'OWNER', displayName: '김지윤',
  ownerContext: { activeStoreIds: [21], onboardingComplete: true, entitlementState: 'ACTIVE' } }
const staff = { accountId: 13, role: 'STAFF', displayName: '박서준', entitlementActive: true,
  staffContext: { storeId: 21, storeName: '모닝베이크 연남점', canViewDashboard: false } }
const payment = { paymentId: 45, provider: 'KAKAOPAY', amount: 9900, status: 'APPROVED', refundable: true }

/** 뷰포트 안에 열리고 가로로 잘리지 않는지 확인한다. */
async function insideViewport(locator, width, height = 850) {
  const bounds = await locator.boundingBox()
  assert.ok(bounds && bounds.x >= 0 && bounds.x + bounds.width <= width && bounds.y >= 0
    && bounds.y + bounds.height <= height, JSON.stringify(bounds))
  assert.ok(await locator.evaluate(node => node.scrollWidth <= node.clientWidth))
}

/** 낮은 화면에서도 활성 업무를 바로 확인하고 실제 목록 링크로 이동할 수 있어야 한다. */
async function checkShortMenu(page, width, shot) {
  const mobile = width < 1024
  const height = 380
  await page.setViewportSize({ width, height })
  const menu = page.getByRole('navigation', { name: mobile ? '모바일 점포 메뉴' : '점포 메뉴', exact: true })
  if (mobile) await page.getByRole('button', { name: '점포 메뉴 열기' }).click()
  const selected = menu.locator('a[aria-current=page]')
  assert.equal(await selected.getAttribute('href'), '/stores/21/handover-posts')
  await page.waitForFunction(() => {
    const list = document.querySelector('dialog[open] nav') ?? document.querySelector('aside nav')
    const nav = list.getBoundingClientRect()
    const active = list.querySelector('[aria-current]').getBoundingClientRect()
    return nav.height > 0 && active.top >= nav.top && active.bottom <= nav.bottom
  })
  await insideViewport(menu, width, height)
  await shot('short-menu')
  await menu.getByRole('link', { name: '품목·재고' }).click()
  await page.getByRole('heading', { name: '품목·재고' }).waitFor()
  await page.setViewportSize({ width, height: 850 })
}

/** 현재 메뉴와 키보드 복귀, 모바일 모달의 배경 차단 및 화면 전환을 확인한다. */
async function checkNavigation(page, width, shot) {
  const mobile = width < 1024
  const open = page.getByRole('button', { name: '점포 메뉴 열기' })
  const menu = page.getByRole('navigation', { name: mobile ? '모바일 점포 메뉴' : '점포 메뉴', exact: true })
  const close = page.getByRole('button', { name: '메뉴 닫기' })
  const selected = menu.locator('a[aria-current=page]')
  const focused = locator => locator.evaluate(node => node === document.activeElement)
  if (mobile) {
    await open.focus()
    await page.keyboard.press('Enter')
    await close.waitFor()
    assert.ok(await focused(close))
    assert.ok(await page.locator('dialog:modal').count())
    await shot('navigation')
  }
  await insideViewport(menu, width)
  assert.equal(await selected.getAttribute('href'), '/stores/21/dashboard')
  assert.equal(await menu.getByRole('link').count(), 14)
  if (mobile) {
    await page.keyboard.press('Escape')
    await close.waitFor({ state: 'hidden' })
    assert.ok(await focused(open))
    await open.click()
    await page.mouse.click(width - 5, 180)
    await close.waitFor({ state: 'hidden' })
    await open.click()
    await close.waitFor()
    await page.setViewportSize({ width: 1100, height: 850 })
    await page.locator('dialog[open]').waitFor({ state: 'detached' })
    await page.setViewportSize({ width, height: 850 })
  }
  assert.equal(await page.getByRole('link', { name: /점포 전환/ }).getAttribute('href'), '/stores')
  const bell = page.getByRole('button', { name: '알림, 미열람 5건' })
  await bell.click()
  const notifications = page.getByRole('region', { name: '알림' })
  await notifications.getByRole('list').waitFor()
  await insideViewport(notifications, width)
  await shot('notifications')
  const profile = page.locator('summary[aria-label="계정 메뉴"]')
  await profile.click()
  await notifications.waitFor({ state: 'hidden' })
  const panel = page.getByRole('navigation', { name: '계정 메뉴' })
  await insideViewport(panel, width)
  assert.equal(await panel.getByRole('link', { name: '점주 게시판' }).getAttribute('href'), '/owner-posts')
  await page.keyboard.press('Tab')
  assert.ok(await focused(panel.getByRole('link').first()))
  await page.keyboard.press('Escape')
  assert.ok(await focused(profile))
  await panel.waitFor({ state: 'hidden' })
}

/** 점포 선택과 역할을 확인하기 전에는 추천 본문과 업무 API를 열지 않는다. */
async function checkRecommendationAccess(page, origin, width, selectAccount) {
  const paths = ['/recommendations', '/recommendations/history']
  const heading = name => page.getByRole('heading', { name, exact: true, level: 1 })
  const requests = []
  const record = request => {
    const path = new URL(request.url()).pathname
    if (/^\/api\/stores\/\d+\/(items|recommendations)/.test(path)) requests.push(path)
  }
  page.on('request', record)
  for (const id of [22, 21]) {
    for (const path of paths) {
      await page.goto(origin + '/stores/' + id + path)
      await heading('점포 선택').waitFor()
      assert.equal(page.url(), origin + '/stores')
      assert.equal(await page.locator('a[href*="/recommendations"], .recommendation-filters, .entry-form').count(), 0)
    }
    await page.evaluate(() => localStorage.removeItem('stockflow.selected-store.12'))
  }
  await page.evaluate(() => localStorage.setItem('stockflow.selected-store.12', '21'))
  selectAccount(staff)
  for (const path of paths) {
    const url = origin + '/stores/21' + path
    await page.goto(url)
    await heading('권한 없음').waitFor()
    await page.reload()
    await heading('권한 없음').waitFor()
    assert.equal(page.url(), url)
    if (width < 1024) await page.getByRole('button', { name: '점포 메뉴 열기' }).click()
    assert.equal(await page.locator('a[href*="/recommendations"], .recommendation-filters, form[aria-label="추천 요청"]').count(), 0)
  }
  page.off('request', record)
  assert.deepEqual(requests, [])
  selectAccount(owner)
}

/** 점원 로그아웃 후 점주 로그인과 세션 만료가 서로 다른 안내를 표시하는지 확인한다. */
async function checkLoginRouting(page, origin, noOverflow) {
  const heading = name => page.getByRole('heading', { name, exact: true, level: 1 })
  const expired = page.getByRole('alert').filter({ hasText: '인증이 만료되었습니다.' })
  await page.goto(origin + '/bad-path')
  await heading('화면을 찾을 수 없음').waitFor()
  assert.equal(page.url(), origin + '/bad-path')
  await page.goto(origin + '/billing/return/bad')
  await heading('로그인').waitFor()
  assert.equal(page.url(), origin + '/login')
  assert.equal(await expired.count(), 0)
  await page.evaluate(() => localStorage.removeItem('stockflow.selected-store.12'))
  await page.locator('form [name=email]').fill('owner@example.test')
  await page.locator('form [name=password]').fill(crypto.randomUUID())
  await page.getByRole('button', { name: '로그인', exact: true }).click()
  await page.locator('canvas').first().waitFor()
  assert.equal(page.url(), origin + '/stores/21/dashboard')
  assert.equal(await page.evaluate(() => localStorage.getItem('stockflow.selected-store.12')), '21')
  const refresh = origin + '/api/auth/refresh'
  await page.route(refresh, route => route.fulfill({
    status: 401, json: { code: 'UNAUTHENTICATED', message: '인증이 필요합니다.' },
  }), { times: 1 })
  await page.reload()
  await heading('로그인').waitFor()
  await expired.waitFor()
  assert.equal(page.url(), origin + '/login')
  assert.equal(await page.locator('canvas, a[href^="/stores/"]').count(), 0)
  await noOverflow()
  return [{ status: 401, url: refresh }]
}

/** 실제 인증 서버와 결제사에 연결하지 않고 빌드된 앱의 표시 및 키보드 동작을 검증한다. */
async function check(browser, origin, width, suite) {
  const context = await browser.newContext({ viewport: { width, height: 850 }, colorScheme: 'light',
    storageState: { cookies: [], origins: [{ origin, localStorage: [{ name: 'stockflow.selected-store.12', value: '21' }] }] } })
  const page = await context.newPage()
  const errors = []
  const refunds = []
  let account = owner
  let storeName = '모닝베이크 성수점'
  const sid = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  context.setDefaultTimeout(6000)
  page.on('pageerror', error => errors.push(error.message))
  page.on('dialog', dialog => { errors.push('기본 확인창'); void dialog.dismiss() })
  page.on('response', response => { if (response.status() >= 400) errors.push({ status: response.status(), url: response.url() }) })
  await context.route('**/*', async route => {
    const request = route.request()
    const url = new URL(request.url())
    if (url.origin !== origin) {
      errors.push(url.origin)
      return route.abort()
    }
    if (!url.pathname.startsWith('/api/')) return route.continue()
    const reply = data => route.fulfill({ json: { code: 'SUCCESS', data } })
    switch (url.pathname) {
      case '/api/auth/owners/login':
      case '/api/auth/refresh': return reply({ accessToken: `test.${sid}.test`, expiresIn: 900 })
      case '/api/auth/me': return reply(account)
      case '/api/auth/logout': return reply(null)
      case '/api/notifications':
        if (account.role !== 'OWNER') errors.push('점원 알림 요청')
        return reply({ items: Array.from({ length: 5 }, (_, i) => ({
          id: i + 1, type: 'STOCK_SHORTAGE', storeId: 21, itemId: null, readAt: null,
          notifiedAt: '2026-12-17T05:31:00Z',
        })), page: 0, size: 20, totalElements: 5, unreadCount: 5 })
      case '/api/stores/21': return reply({ id: 21, name: storeName })
      case '/api/stores': return reply({ items: [], page: 0, size: 100, totalElements: 0 })
      case '/api/suppliers':
      case '/api/staff': return reply({ items: [], page: 0, size: 100, totalElements: 0 })
      case '/api/stores/21/items': return reply({ items: [], totalElements: 0 })
      case '/api/stores/21/handover-posts': return reply({ items: [], page: 0, size: 20, totalElements: 0 })
      case '/api/stores/21/dashboard': return reply({ months: [{ month: '2026-12', revenue: 123456, itemSales: [] }] })
      case '/api/entitlements/current': return reply({ state: 'ACTIVE' })
      case '/api/payments': return reply({ items: [payment], totalElements: 1 })
      case '/api/payments/45': return reply(payment)
      case '/api/payments/45/refunds':
        refunds.push(request.headers()['idempotency-key'])
        return reply({ status: 'SUCCEEDED' })
      default:
        if (/^\/api\/stores\/21\/usage-days\/[0-9-]+\/closure$/.test(url.pathname)) {
          return reply({ businessDate: url.pathname.split('/')[5], closed: false, closedAt: null })
        }
        errors.push(url.pathname)
        return route.abort()
    }
  })
  const button = name => page.getByRole('button', { name, exact: true })
  const shot = async name => {
    if (process.env.UI_TEST_SHOTS) await page.screenshot({
      path: join(process.env.UI_TEST_SHOTS, `${name}-${width}.png`),
      fullPage: /^(board-|billing-(light|dark))/.test(name) || name.startsWith('manage-') || name.startsWith('purchase-') || name.startsWith('dashboard-') || name.startsWith('items-') || name.startsWith('entry-') && width < 1024,
    })
  }
  const noOverflow = async () => assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
  try {
    if (suite === 'storeSelection') {
      account = { ...owner, ownerContext: { ...owner.ownerContext, activeStoreIds: [21, 22] } }
      await checkStoreSelection(page, origin)
      assert.deepEqual(errors, [])
      console.log(width + 'px 두 탭의 점포 전환·판매 확인 취소·발주 추천 및 이력 요청 차단 검증 통과')
      return
    }
    if (suite === 'boardBilling') {
      const expectedErrors = await checkBoardBilling({ page, origin, width, shot, noOverflow, owner, staff,
        inside: locator => insideViewport(locator, width) })
      assert.deepEqual(errors, expectedErrors)
      console.log(width + 'px 게시판·알림·결제·환불 검증 통과')
      return
    }
    if (suite === 'management') {
      const expectedErrors = await checkManagement({ page, origin, width, shot, noOverflow, owner, staff })
      assert.deepEqual(errors, expectedErrors)
      console.log(width + 'px 점포·점원·설정·계정 검증 통과')
      return
    }
    if (!process.env.UI_TEST_DASHBOARD_ONLY) {
      await checkRecommendationAccess(page, origin, width, next => { account = next })
    }
    if (process.env.UI_TEST_PURCHASE_ONLY) {
      await checkPurchase({ page, origin, width, shot, noOverflow })
      assert.deepEqual(errors, [])
      console.log(width + 'px 발주·거래처·추천 검증 통과')
      return
    }
    const expectedMenuErrors = !process.env.UI_TEST_DASHBOARD_ONLY && [1440, 390].includes(width)
      ? await checkStoreMenuContext(page, origin) : []
    await page.goto(origin + '/stores/21/dashboard')
    await page.locator('canvas').first().waitFor()
    await page.evaluate(() => document.fonts.ready)
    assert.ok(await page.evaluate(() => document.fonts.check('16px Pretendard')))
    assert.equal(await page.locator('link[rel=icon]').getAttribute('href'), '/favicon.svg')
    assert.ok(await page.locator('img[src="/favicon.svg"]').evaluate(image => image.naturalWidth > 0))
    await checkNavigation(page, width, shot)
    await checkDashboard({ page, origin, width, shot, noOverflow })
    account = { ...staff, staffContext: { ...staff.staffContext, canViewDashboard: true } }
    await checkDashboard({ page, origin, width, shot, noOverflow, staff: true })
    account = owner
    if (process.env.UI_TEST_DASHBOARD_ONLY) {
      assert.deepEqual(errors, [])
      console.log(width + 'px 점주·점원 대시보드 검증 통과')
      return
    }
    await page.goto(origin + '/billing')
    await page.reload()
    await button('상세 보기').click()
    assert.equal(await page.locator('html').getAttribute('data-theme'), 'dark')
    assert.ok(await page.locator('img[src="/favicon.svg"]').evaluate(image => image.naturalWidth > 0))
    const trigger = button('전액 환불 요청')
    await trigger.focus()
    await page.keyboard.press('Enter')
    await page.getByRole('dialog', { name: '전액 환불 확인' }).waitFor()
    const focused = () => page.evaluate(() => document.activeElement.textContent)
    assert.equal(await focused(), '취소')
    await page.keyboard.press('Shift+Tab')
    assert.equal(await focused(), '확인')
    await page.keyboard.press('Tab')
    assert.equal(await focused(), '취소')
    await noOverflow()
    await shot('refund-dark')
    await page.keyboard.press('Escape')
    assert.equal(await focused(), '전액 환불 요청')
    assert.equal(await page.evaluate(() => localStorage.getItem('stockflow.billing.refund.12.45')), null)
    assert.deepEqual(refunds, [])
    await trigger.click()
    await button('확인').click()
    await page.getByText('서버에서 전액 환불을 확인했습니다.', { exact: false }).waitFor()
    assert.equal(refunds.length, 1)
    assert.ok(refunds[0])
    await page.goto(origin + '/stores/21/handover-posts')
    await page.getByText('아직 등록된 글이 없습니다.').waitFor()
    await checkShortMenu(page, width, shot)
    await checkPurchase({ page, origin, width, shot, noOverflow })
    await checkItems({ page, origin, shot, noOverflow })
    await checkInventory({ page, origin, shot, noOverflow })
    storeName = 'StockFlow'.repeat(10)
    account = { ...owner, displayName: '매우긴계정이름'.repeat(10) }
    await page.goto(origin + '/stores/21/dashboard')
    await page.locator('canvas').first().waitFor()
    await page.locator('summary[aria-label="계정 메뉴"]').click()
    await insideViewport(page.getByRole('navigation', { name: '계정 메뉴' }), width)
    await noOverflow()
    await shot('long-names')
    account = staff
    await checkItems({ page, origin, shot, noOverflow, staff: true })
    await page.getByRole('heading', { name: '품목·재고' }).waitFor()
    assert.equal(await page.locator('a[href="/stores/21/dashboard"],a[href="/staff"],a[href="/stores"]').count(), 0)
    assert.equal(await page.locator('a[href="/stores/21/issues"]').count(), 1)
    await noOverflow()
    await shot('staff')
    await checkInventory({ page, origin, shot, noOverflow, staff: true })
    await page.goto(origin + '/stores/22/dashboard')
    await page.getByRole('heading', { name: '권한 없음' }).waitFor()
    assert.equal(await page.getByText(staff.staffContext.storeName).count(), 0)
    assert.equal(await page.locator('a[href^="/stores/22/"]').count(), 0)
    assert.ok(await page.locator('a[href="/stores/21/work"]').count())
    await shot('denied')
    account = { ...staff, entitlementActive: false }
    await page.goto(origin + '/stores/21/work')
    await page.getByRole('heading', { name: '이용권 만료' }).waitFor()
    assert.equal(await page.locator('a[href^="/stores/"]').count(), 0)
    assert.equal(await page.getByRole('link', { name: '내 계정으로 이동' }).getAttribute('href'), '/account')
    await noOverflow()
    await shot('expired')
    await page.getByRole('link', { name: '내 계정으로 이동' }).click()
    await button('로그아웃').click()
    await page.getByRole('heading', { name: '로그인', exact: true }).waitFor()
    assert.equal(await page.getByText(/인증이 만료되었습니다/).count(), 0)
    await noOverflow()
    await shot('login')
    await page.getByRole('link', { name: '점주 가입', exact: true }).click()
    await page.getByRole('heading', { name: '점주 가입', exact: true }).waitFor()
    await noOverflow()
    await shot('signup')
    assert.deepEqual(errors, expectedMenuErrors)
    account = owner
    const expectedErrors = await checkLoginRouting(page, origin, noOverflow)
    assert.deepEqual(errors, [...expectedMenuErrors, ...expectedErrors])
    console.log(width + 'px 대시보드, 판매·출고·실사·실입고, 발주·거래처·추천, 품목 검색·상세, 메뉴·알림·접근 안내, 로그인·인증 만료·404, 모드, 차트, 입력, 파비콘, 환불 및 포커스 검증 통과')
  } catch (error) {
    console.error(page.url(), errors)
    await shot('failed')
    throw error
  } finally {
    await context.close()
  }
}

// Vite 개발용 백엔드 프록시를 제외한 로컬 빌드만 사용한다.
const server = await preview({ configFile: false, preview: { host: '127.0.0.1', port: 0 } })
try {
  const browser = await chromium.launch({ headless: true, channel: process.env.UI_TEST_BROWSER_CHANNEL })
  try {
    const origin = new URL(server.resolvedUrls.local[0]).origin
    for (const width of [1440, 390, 320, 768, 1024]) {
      // 비밀번호 변경은 재로그인이 필요하므로 나머지 화면과 브라우저 세션을 분리한다.
      const mainOnly = process.env.UI_TEST_PURCHASE_ONLY || process.env.UI_TEST_DASHBOARD_ONLY
      if (!mainOnly && !process.env.UI_TEST_MANAGEMENT_ONLY) await check(browser, origin, width, 'boardBilling')
      if (!mainOnly && !process.env.UI_TEST_BOARD_BILLING_ONLY) await check(browser, origin, width, 'management')
      if (!process.env.UI_TEST_MANAGEMENT_ONLY && !process.env.UI_TEST_BOARD_BILLING_ONLY) {
        if ([1440, 390].includes(width) && !process.env.UI_TEST_DASHBOARD_ONLY) {
          await check(browser, origin, width, 'storeSelection')
        }
        await check(browser, origin, width)
      }
    }
  } finally { await browser.close() }
} finally { await server.close() }
