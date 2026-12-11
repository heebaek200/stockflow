// 실행: PLAYWRIGHT_MODULE에 설치된 playwright 경로를 지정하고 Vite 서버를 시작한다.
const assert = require('node:assert/strict')
const { randomUUID } = require('node:crypto')
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || 'playwright')
const origin = process.env.DASHBOARD_UI_ORIGIN || 'https://localhost:5173'

;(async () => {
  const browser = await chromium.launch({ headless: true, executablePath: process.env.PLAYWRIGHT_EXECUTABLE_PATH || undefined })
  try {
    let passed = 0
    for (const viewport of [{ width: 1440, height: 1000 }, { width: 390, height: 844 }]) {
      const context = await browser.newContext({ ignoreHTTPSErrors: true, viewport })
      const sid = randomUUID()
      const token = `e30.${Buffer.from(JSON.stringify({ sid })).toString('base64url')}.test`
      let role = 'OWNER', allowed = true, entitled = true, failure, delayed, empty = false, large = false
      const requests = []
      const account = () => ({ accountId: 59, role, displayName: '검증 계정', entitlementActive: entitled,
        ownerContext: { activeStoreIds: [1, 2], onboardingComplete: true, entitlementState: 'ACTIVE' },
        staffContext: { storeId: 2, canViewDashboard: allowed } })
      const errors = []
      const page = await context.newPage()
      page.on('pageerror', error => errors.push(error.message))
      await context.route('**/api/**', async route => {
        const url = new URL(route.request().url()), path = url.pathname
        if (!path.startsWith('/api/')) return route.continue()
        const json = (data, status = 200, code = 'SUCCESS') => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ status, code, data, message: status === 500 ? '서버 오류입니다.' : code }) })
        if (path.endsWith('/refresh')) return json({ accessToken: token, expiresIn: 900 })
        if (path.endsWith('/me')) return json(account())
        if (path === '/api/stores') return json({ items: [{ id: 1, name: '첫째점' }, { id: 2, name: '둘째점' }], size: 100, totalElements: 2 })
        if (/^\/api\/stores\/[12]$/.test(path)) return json({ id: Number(path.at(-1)), name: path.endsWith('1') ? '첫째점' : '둘째점' })
        if (path.endsWith('/dashboard')) {
          requests.push(url)
          if (large) return route.fulfill({ contentType: 'application/json', body: '{"data":{"months":[{"month":"2026-12","revenue":9223372036854775807,"itemSales":[{"itemId":9007199254740992,"itemName":"큰 정수 품목","unit":"EA","quantity":-9223372036854775808},{"itemId":9007199254740993,"itemName":"큰 정수 품목","unit":"EA","quantity":1}]}]}}' })
          const response = { months: [
            { month: '2026-10', revenue: 0, itemSales: [] },
            { month: '2026-11', revenue: url.searchParams.get('fromMonth') === '2026-01' ? 77777 : path.includes('/1/') ? 11111 : -10000, itemSales: [{ itemId: 1, itemName: '판매 품목', unit: 'EA', quantity: -3 }] },
            { month: new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit' }).format(new Date()), revenue: 0,
              itemSales: [{ itemId: 1, itemName: '판매 품목', unit: 'EA', quantity: 0 }, { itemId: 2, itemName: '중량 품목', unit: 'G', quantity: 12 }, { itemId: 3, itemName: '용량 품목', unit: 'ML', quantity: 20 }] },
          ] }
          if (delayed) { const wait = delayed; delayed = null; await wait }
          return failure ? json(null, failure === 'INTERNAL_ERROR' ? 500 : 403, failure) : json(empty ? { months: response.months.map(m => ({ ...m, revenue: 0, itemSales: [] })) } : response)
        }
        throw new Error(`예상하지 않은 API: ${path}`)
      })
      await page.goto(`${origin}/stores`)
      await page.getByRole('link', { name: '첫째점 선택' }).click()
      await page.getByRole('table').waitFor()
      assert.ok((await page.getByRole('table').innerText()).includes('11,111'))
      assert.equal(requests.at(-1).search, '')
      await page.goto(`${origin}/stores`)
      await page.getByRole('link', { name: '둘째점 선택' }).click()
      await page.getByRole('table').waitFor()
      const table = await page.getByRole('table').innerText()
      for (const value of ['-10,000', '-3', 'EA', 'G', 'ML', '집계 중']) assert.ok(table.includes(value), value)
      assert.ok(!table.includes('11,111'))
      assert.ok(await page.getByRole('heading', { name: '일별 소비 입력 마감 · 점주' }).isVisible())
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth), false)
      await page.getByLabel('시작 월', { exact: true }).fill('2026-01')
      await page.getByLabel('종료 월', { exact: true }).fill('2026-02')
      let release
      delayed = new Promise(resolve => { release = resolve })
      const before = requests.length
      await page.getByRole('button', { name: '조회', exact: true }).click()
      await page.getByText('월별 통계를 불러오는 중입니다.', { exact: true }).waitFor()
      while (requests.length === before) await new Promise(resolve => setTimeout(resolve, 10))
      await page.getByLabel('시작 월', { exact: true }).fill('2026-03')
      await page.getByLabel('종료 월', { exact: true }).fill('2026-04')
      await page.getByRole('button', { name: '조회', exact: true }).click()
      await page.getByRole('table').waitFor()
      assert.equal(requests.at(-1).searchParams.get('fromMonth'), '2026-03')
      const lateResponse = page.waitForResponse(response => response.url().includes('fromMonth=2026-01'))
      release()
      // 늦은 응답까지 완료된 뒤에도 현재 조회 기간을 유지한다.
      await lateResponse
      assert.ok((await page.locator('main').innerText()).includes('2026-03 ~ 2026-04'))
      assert.ok(!(await page.getByRole('table').innerText()).includes('77,777'))
      failure = 'INTERNAL_ERROR'
      await page.getByRole('button', { name: '조회', exact: true }).click()
      await page.getByRole('button', { name: '다시 시도' }).waitFor()
      assert.equal(await page.getByRole('table').count(), 0)
      failure = null
      await page.getByRole('button', { name: '다시 시도' }).click()
      await page.getByRole('table').waitFor()
      assert.equal(requests.at(-1).searchParams.get('toMonth'), '2026-04')
      large = true
      await page.getByRole('button', { name: '조회', exact: true }).click()
      await page.getByRole('cell', { name: '9,223,372,036,854,775,807', exact: true }).waitFor()
      assert.ok((await page.getByRole('table').innerText()).includes('-9,223,372,036,854,775,808'))
      assert.equal(await page.getByRole('columnheader').count(), 4)
      assert.ok((await page.locator('figure').first().innerText()).includes('9,223,372,036,854,775,807'))
      large = false
      empty = true
      await page.getByRole('button', { name: '조회', exact: true }).click()
      await page.getByText(/조회 기간에 집계된 판매 기록이 없습니다/).waitFor()
      role = 'STAFF'; empty = false
      await page.reload()
      await page.getByRole('table').waitFor()
      assert.equal(await page.getByText(/일별 소비 입력 마감/).count(), 0)
      failure = 'ACCESS_DENIED'; allowed = false
      await page.getByRole('button', { name: '조회', exact: true }).click()
      await page.getByRole('heading', { name: '권한 없음' }).waitFor()
      assert.equal(await page.getByRole('table').count(), 0)
      failure = null; allowed = true
      await page.reload()
      await page.getByRole('table').waitFor()
      failure = 'ACCESS_DENIED'; entitled = false
      await page.getByRole('button', { name: '조회', exact: true }).click()
      await page.getByRole('heading', { name: '이용권 만료' }).waitFor()
      assert.equal(await page.getByRole('table').count(), 0)
      assert.deepEqual(errors, [])
      await context.close()
      passed++
      console.log(`${viewport.width}px: 점포 전환·단위·음수·0·빈 월·현재 월·경합·재시도·점원·권한 회수·만료 통과`)
    }
    console.log(`브라우저 검증 ${passed}개 화면 크기 통과 (API 응답 대역 사용)`)
  } finally { await browser.close() }
})().catch(error => { console.error(error); process.exitCode = 1 })
