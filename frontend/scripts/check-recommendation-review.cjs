// 프로덕션 빌드를 preview로 실행한 뒤 사용한다. 모의 API로 리뷰의 지연·권한·201개 목록을 재현한다.
// REVIEW_UI_ORIGIN 기본값: https://localhost:5181 / --before는 수정 전 측정값만 기록한다.
const assert = require('node:assert/strict')
const { randomUUID } = require('node:crypto')
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || process.env.USERPROFILE + '/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright')
const origin = process.env.REVIEW_UI_ORIGIN || 'https://localhost:5181'
const before = process.argv.includes('--before')
const initial = { lookbackDays: 28, coverageDays: 7, leadTimeDays: null, shelfLifeDays: null, forecastBasis: 'DAILY_AVERAGE', safetyStockBasis: 'DAILY_CONSUMPTION_PERCENT', safetyStockRate: 0.4, minimumOrderQuantity: 1, orderMultiple: 1 }
function gate() {
  let release, notify
  return { wait: new Promise(resolve => { release = resolve }), arrived: new Promise(resolve => { notify = resolve }), release: () => release(), notify: () => notify() }
}
async function setup(browser, viewport = { width: 1440, height: 900 }, count = 2) {
  const context = await browser.newContext({ ignoreHTTPSErrors: true, viewport })
  await context.addInitScript(() => localStorage.setItem('stockflow.selected-store.1', '21'))
  const token = `test.${Buffer.from(JSON.stringify({ sid: randomUUID() })).toString('base64url')}.test`
  const state = { puts: 0, lists: [], denied: false, reorder: {}, closure: {}, items: Array.from({ length: count }, (_, i) => ({ id: i + 1, name: `품목 ${i + 1}`, baseUnit: i % 2 ? 'ML' : 'G' })) }
  const errors = []
  await context.route('**/api/**', async route => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname, method = request.method()
    const json = (data, status = 200, code = 'SUCCESS') => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ status, code, message: code, data, errors: [] }) })
    if (path.endsWith('/refresh') || path.endsWith('/login')) return json({ accessToken: token, expiresIn: 900 })
    if (path.endsWith('/me')) return json({ accountId: 1, role: 'OWNER', displayName: '리뷰 검증', entitlementActive: true, ownerContext: { activeStoreIds: [21, 22], entitlementState: 'ACTIVE', onboardingComplete: false } })
    if (/^\/api\/stores\/\d+$/.test(path)) {
      // 해시 탐색 시점 이후 CSR 대상이 생기는 조건을 재현한다.
      await new Promise(resolve => setTimeout(resolve, 80))
      return json({ id: Number(path.split('/').at(-1)), name: '리뷰 검증점' })
    }
    if (path === '/api/stores') return json({ items: [{ id: 21, name: '리뷰 검증점' }], totalElements: 1 })
    if (path.endsWith('/onboarding')) return json({ steps: ['STORE_REGISTRATION', 'ITEM_SETUP', 'INITIAL_STOCK', 'REORDER_SETTINGS', 'ALERT_SETTINGS'].map(stepCode => ({ stepCode, completedAt: null })) })
    if (path.endsWith('/stock-alerts')) return json({ headerEnabled: true, emailEnabled: false, dailySendAt: '09:00' })
    if (path.endsWith('/items')) {
      state.lists.push(url.search)
      const page = Number(url.searchParams.get('page'))
      return json({ items: state.items.slice(page * 100, (page + 1) * 100), totalElements: state.items.length })
    }
    if (path.endsWith('/turnover-settings')) return json({ templateCode: 'NET_SALES', customFormula: null })
    if (path.endsWith('/turnover')) return json({ turnover: null, unit: 'G', averageClosingStock: null, netSales: 0, consumptionIssues: 0, numerator: 0, unavailableReason: 'NO_CLOSING_STOCK_DATA' })
    if (path.endsWith('/dashboard')) return json({ months: [] })
    if (method === 'PUT') {
      state.puts++
      if (state.denied) return json(null, 403, 'ENTITLEMENT_REQUIRED')
    }
    if (path.endsWith('/reorder-settings')) {
      const id = path.split('/').at(-2)
      if (method === 'PUT') {
        if (state.holdReorder) { const hold = state.holdReorder; state.holdReorder = null; hold.notify(); await hold.wait }
        if (state.failSave) return json(null, 500, 'INTERNAL_ERROR')
        state.reorder[id] = request.postDataJSON()
      }
      return json(state.reorder[id] || initial)
    }
    if (path.endsWith('/seasons')) return json({ seasons: [] })
    if (path.endsWith('/closure')) {
      const date = path.split('/').at(-2)
      if (method === 'PUT') {
        if (state.holdClosure) { const hold = state.holdClosure; state.holdClosure = null; hold.notify(); await hold.wait }
        if (state.failSave) return json(null, 500, 'INTERNAL_ERROR')
        state.closure[date] = request.postDataJSON().closed
      }
      const closed = state.closure[date] || false
      return json({ businessDate: date, closed, closedAt: closed ? '2026-12-17T01:00:00Z' : null })
    }
    errors.push(`예상 외 API ${method} ${path}`)
    return json(null, 500, 'INTERNAL_ERROR')
  })
  const page = await context.newPage()
  page.setDefaultTimeout(8000)
  page.on('pageerror', error => errors.push(error.message))
  const close = async () => { assert.deepEqual(errors, []); await context.close() }
  return { page, state, close }
}
const panel = page => page.getByRole('region', { name: '품목 추천 설정', exact: true })
const input = (page, name) => panel(page).getByLabel(name, { exact: name !== '추천 설정 품목' })
async function settle(page) { await page.evaluate(() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))) }
function check(condition, message) { if (!before) assert.ok(condition, message) }

;(async () => {
  const browser = await chromium.launch({ headless: true, channel: 'msedge' })
  try {
    const { page, state, close } = await setup(browser)
    await page.goto(`${origin}/stores/21/settings`)
    await panel(page).waitFor({ timeout: 5000 }).catch(async error => { console.log(await page.locator('body').innerText()); throw error })
    await input(page, '추천 설정 품목').selectOption('1')
    await input(page, '소비량 참조 기간 (일)').fill('35')
    const hold = gate(); state.holdReorder = hold
    await panel(page).getByRole('button', { name: '추천 설정 저장', exact: true }).click()
    await hold.arrived
    const locked = await input(page, '추천 설정 품목').isDisabled()
    if (!locked) {
      await input(page, '추천 설정 품목').selectOption('2')
      await input(page, '소비량 참조 기간 (일)').waitFor()
      await input(page, '추천 설정 품목').selectOption('1')
      await input(page, '소비량 참조 기간 (일)').waitFor()
    }
    const completed = page.waitForResponse(r => r.url().endsWith('/reorder-settings') && r.request().method() === 'PUT')
    hold.release(); await completed; await settle(page)
    const shown = await input(page, '소비량 참조 기간 (일)').inputValue()
    await input(page, '커버 기간 (일)').fill('9')
    await panel(page).getByRole('button', { name: '추천 설정 저장', exact: true }).click()
    await panel(page).getByText('저장했습니다.', { exact: true }).waitFor()
    console.log(JSON.stringify({ 항목: 'P2-1 추천 저장', 선택잠금: locked, 표시참조일: shown, 후속저장참조일: state.reorder['1'].lookbackDays }))
    check(locked && shown === '35' && state.reorder['1'].lookbackDays === 35, '추천 저장 대상 잠금·값 유지')
    if (!before) {
      state.failSave = true
      await panel(page).getByRole('button', { name: '추천 설정 저장', exact: true }).click()
      await panel(page).getByText('INTERNAL_ERROR', { exact: true }).waitFor()
      assert.equal(await input(page, '추천 설정 품목').isDisabled(), false)
      state.failSave = false
    }
    await input(page, '소비량 참조 기간 (일)').fill('44')
    state.denied = true
    await panel(page).getByRole('button', { name: '추천 설정 저장', exact: true }).click()
    await panel(page).getByText('ENTITLEMENT_REQUIRED', { exact: true }).waitFor()
    const kept = await input(page, '소비량 참조 기간 (일)').inputValue()
    await input(page, '추천 설정 품목').selectOption('2')
    await input(page, '소비량 참조 기간 (일)').waitFor()
    const noSave = await panel(page).getByRole('button', { name: '추천 설정 저장', exact: true }).count() === 0
    const seasonLocked = await page.getByRole('region', { name: '시즌 설정', exact: true }).getByRole('button', { name: '시즌 추가', exact: true }).isDisabled()
    console.log(JSON.stringify({ 항목: 'P2-2 품목 전환·시즌 공유', 실패입력: kept, 품목변경후저장제한: noSave, 시즌제한: seasonLocked }))
    check(kept === '44' && noSave && seasonLocked, '추천 만료 상태 공유')
    await close()

    const closure = await setup(browser)
    await closure.page.goto(`${origin}/stores/21/dashboard`)
    const area = closure.page.getByRole('region', { name: '일별 소비 입력 마감', exact: true })
    const dateInput = area.getByLabel('마감 업무일 (한국)', { exact: true })
    await area.getByRole('button', { name: '소비 입력 마감', exact: true }).waitFor()
    const date = await dateInput.inputValue()
    const holdDate = gate(); closure.state.holdClosure = holdDate
    await area.getByRole('button', { name: '소비 입력 마감', exact: true }).click()
    await holdDate.arrived
    const lockedDate = await dateInput.isDisabled()
    if (!lockedDate) {
      await dateInput.fill('2026-12-15')
      await area.getByRole('button', { name: '소비 입력 마감', exact: true }).waitFor()
      await dateInput.fill(date)
      await area.getByRole('button', { name: '소비 입력 마감', exact: true }).waitFor()
    }
    const dateResponse = closure.page.waitForResponse(r => r.url().endsWith('/closure') && r.request().method() === 'PUT')
    holdDate.release(); await dateResponse; await settle(closure.page)
    const closed = await area.getByRole('button', { name: '소비 마감 해제', exact: true }).count() > 0
    console.log(JSON.stringify({ 항목: 'P2-1 소비 마감', 날짜잠금: lockedDate, 완료후화면마감: closed }))
    check(lockedDate && closed, '마감 대상 잠금')
    if (!before) {
      closure.state.failSave = true
      await area.getByRole('button', { name: '소비 마감 해제', exact: true }).click()
      await area.getByText('INTERNAL_ERROR', { exact: true }).waitFor()
      assert.equal(await dateInput.isDisabled(), false)
      closure.state.failSave = false
    }
    closure.state.denied = true
    await area.getByRole('button', { name: closed ? '소비 마감 해제' : '소비 입력 마감', exact: true }).click()
    await area.getByText('ENTITLEMENT_REQUIRED', { exact: true }).waitFor()
    await dateInput.fill('2026-12-14')
    await area.getByText('마감 상태:', { exact: false }).waitFor()
    const noClosure = await area.getByRole('button', { name: '소비 입력 마감', exact: true }).count() === 0
    console.log(JSON.stringify({ 항목: 'P2-2 업무일 전환', 변경후마감제한: noClosure }))
    check(noClosure, '업무일 변경 후 만료 유지')
    await closure.close()

    for (const width of [390, 1440]) {
      const ui = await setup(browser, { width, height: width === 390 ? 844 : 900 }, 201)
      await ui.page.goto(`${origin}/stores/21/onboarding`)
      await ui.page.locator('a[href$="/settings#reorder-settings"]').click()
      await input(ui.page, '추천 설정 품목').waitFor()
      await ui.page.getByRole('region', { name: '회전율 설정', exact: true }).getByLabel('회전율 품목').waitFor()
      await settle(ui.page)
      const location = await panel(ui.page).evaluate(el => ({ scroll: scrollY, top: el.getBoundingClientRect().top, viewport: innerHeight }))
      console.log(JSON.stringify({ 항목: 'P3-1 해시·P3-3 목록', 너비: width, ...location, 목록요청: ui.state.lists.length }))
      check(location.scroll > 0 && location.top >= -2 && location.top < location.viewport, '해시 대상 표시 범위')
      check(ui.state.lists.length === 3, '201개 목록 공유')
      if (!before) {
        await ui.page.evaluate(() => scrollTo(0, 0))
        await ui.page.mouse.wheel(0, 50)
        await settle(ui.page)
        const scroll = await ui.page.evaluate(() => scrollY)
        await ui.page.evaluate(() => { const select = document.querySelector('#reorder-settings select'); select.value = '2'; select.dispatchEvent(new Event('change', { bubbles: true })) })
        await settle(ui.page)
        assert.equal(await ui.page.evaluate(() => scrollY), scroll)
      }
      ui.state.lists = []
      await ui.page.goto(`${origin}/stores/21/settings`)
      await input(ui.page, '추천 설정 품목').waitFor()
      await settle(ui.page)
      check(await ui.page.evaluate(() => scrollY) === 0, '일반 설정 스크롤 유지')
      if (width === 390) {
        for (const name of ['콜롬비아 수프리모 후일라 스페셜티 싱글 오리진 에스프레소용 원두 1kg', '가'.repeat(150)]) {
          ui.state.items[0].name = name
          await ui.page.reload()
          await input(ui.page, '추천 설정 품목').waitFor()
          const widthBeforeSelect = await ui.page.evaluate(() => document.documentElement.scrollWidth)
          await input(ui.page, '추천 설정 품목').selectOption('1')
          await input(ui.page, '커버 기간 (일)').waitFor()
          const dimensions = await panel(ui.page).evaluate(el => ({ document: document.documentElement.scrollWidth, select: el.querySelector('select').getBoundingClientRect().right, coverage: el.querySelector('[name="coverageDays"]').getBoundingClientRect().right }))
          console.log(JSON.stringify({ 항목: 'P3-2 긴 품목명', 글자수: name.length, 선택전문서너비: widthBeforeSelect, ...dimensions }))
          check(widthBeforeSelect <= 390 && dimensions.document <= 390 && dimensions.select <= 390 && dimensions.coverage <= 390, '긴 품목명 모바일 너비')
        }
      }
      await ui.close()
    }
    console.log(before ? '수정 전 재현 측정 완료' : '리뷰 브라우저 검증 통과')
  } finally { await browser.close() }
})().catch(error => { console.error(error); process.exitCode = 1 })
