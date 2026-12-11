// Vite 실행 후 PLAYWRIGHT_MODULE과 필요 시 PLAYWRIGHT_EXECUTABLE_PATH를 지정한다.
const assert = require('node:assert/strict')
const { randomUUID } = require('node:crypto')
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || 'playwright')
const origin = process.env.DASHBOARD_UI_ORIGIN || 'https://localhost:5173'

;(async () => {
  const browser = await chromium.launch({ headless: true, executablePath: process.env.PLAYWRIGHT_EXECUTABLE_PATH || undefined })
  try {
    for (const width of [1440, 390]) {
      const context = await browser.newContext({ ignoreHTTPSErrors: true, viewport: { width, height: 1000 } })
      const token = `e30.${Buffer.from(JSON.stringify({ sid: randomUUID() })).toString('base64url')}.test`
      const currentMonth = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit' }).format(new Date())
      let large = false, empty = false, renamed = false
      const errors = [], page = await context.newPage()
      page.on('pageerror', error => errors.push(error.message))
      await context.route('**/api/**', async route => {
        const path = new URL(route.request().url()).pathname
        if (!path.startsWith('/api/')) return route.continue()
        const json = data => route.fulfill({ contentType: 'application/json', body: JSON.stringify({ data }) })
        if (path.endsWith('/refresh')) return json({ accessToken: token, expiresIn: 900 })
        if (path.endsWith('/me')) return json({ accountId: 59, role: 'OWNER', ownerContext: { activeStoreIds: [1], onboardingComplete: true } })
        if (path === '/api/stores') return json({ items: [{ id: 1, name: '차트 검증점' }], size: 100, totalElements: 1 })
        if (path === '/api/stores/1') return json({ id: 1, name: '차트 검증점' })
        if (path.endsWith('/dashboard')) {
          if (large) return route.fulfill({ contentType: 'application/json', body: `{"data":{"months":[{"month":"${currentMonth}","revenue":9223372036854775807,"itemSales":[{"itemId":9007199254740992,"itemName":"동일 품목명","unit":"EA","quantity":-9223372036854775808},{"itemId":9007199254740993,"itemName":"동일 품목명","unit":"EA","quantity":1}]}]}}` })
          const months = [
            { month: '2026-10', revenue: 0, itemSales: [] },
            { month: '2026-11', revenue: -10000, itemSales: [{ itemId: 1, itemName: renamed ? '바뀐 이름' : '동일 품목명', unit: 'EA', quantity: -3 }] },
            { month: currentMonth, revenue: 0, itemSales: [
              { itemId: 1, itemName: renamed ? '바뀐 이름' : '동일 품목명', unit: 'EA', quantity: 0 },
              { itemId: 2, itemName: '중량', unit: 'G', quantity: 120 }, { itemId: 3, itemName: '용량', unit: 'ML', quantity: 250 },
              { itemId: 4, itemName: '동일 품목명', unit: 'EA', quantity: 5 },
            ] },
          ]
          return json({ months: empty ? months.map(m => ({ ...m, revenue: 0, itemSales: [] })) : months })
        }
        throw new Error(`예상하지 않은 요청 ${path}`)
      })
      await page.goto(`${origin}/stores`)
      await page.getByRole('link', { name: '차트 검증점 선택' }).click()
      await page.getByRole('table').waitFor()
      const chartModule = await page.evaluate(() => performance.getEntriesByType('resource').map(r => r.name).find(name => /\/deps\/chart[^/]*\.js/.test(name)))
      assert.ok(chartModule, '실제 Chart.js 모듈 로딩')
      await page.evaluate(async url => { window.reviewChartJs = await import(url) }, chartModule)
      await page.waitForFunction(() => [...document.querySelectorAll('canvas')].length === 5 && [...document.querySelectorAll('canvas')].every(c => window.reviewChartJs.Chart.getChart(c)))
      assert.equal(await page.getByRole('columnheader').count(), 6)
      assert.equal(await page.getByRole('columnheader', { name: '동일 품목명 (EA)', exact: true }).count(), 2)
      assert.equal(await page.getByRole('img', { name: '동일 품목명 순판매량 (EA)', exact: true }).count(), 2)
      assert.deepEqual(await page.getByRole('table').locator('tbody tr').last().locator('td').allTextContents(), ['0', '0', '120', '250', '5'])
      assert.doesNotMatch(await page.locator('main').innerText(), / · #\d+/)
      const shape = await page.locator('canvas').first().evaluate(canvas => {
        const chart = window.reviewChartJs.Chart.getChart(canvas), bars = chart.getDatasetMeta(0).data
        const x = Math.round(chart.scales.x.getPixelForValue(0)), y = Math.round(bars[0].y)
        return { negative: bars[1].x < bars[1].base, zero: chart.data.datasets[0].data[0], marker: [...canvas.getContext('2d').getImageData(x, y, 1, 1).data], label: chart.data.labels[2] }
      })
      assert.equal(shape.negative, true)
      assert.equal(shape.zero, 0)
      assert.deepEqual(shape.marker.slice(0, 3), [52, 112, 77])
      assert.ok(shape.label.includes('집계 중'))
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth), false)
      renamed = true
      await page.getByRole('button', { name: '조회', exact: true }).click()
      await page.getByRole('columnheader', { name: '바뀐 이름 (EA)', exact: true }).waitFor()
      large = true
      await page.getByRole('button', { name: '조회', exact: true }).click()
      await page.getByRole('cell', { name: '9,223,372,036,854,775,807', exact: true }).waitFor()
      assert.equal(await page.getByRole('columnheader').count(), 4)
      assert.ok((await page.getByRole('table').innerText()).includes('-9,223,372,036,854,775,808'))
      assert.doesNotMatch(await page.locator('main').innerText(), /900719925474099[23]| · #\d+/)
      for (const [index, expected] of [[0, '월별 매출: 9,223,372,036,854,775,807 원'], [1, '동일 품목명 순판매량: -9,223,372,036,854,775,808 EA']]) {
        const canvas = page.locator('canvas').nth(index)
        await canvas.scrollIntoViewIfNeeded()
        const box = await canvas.boundingBox()
        const target = await canvas.evaluate(el => { const bar = window.reviewChartJs.Chart.getChart(el).getDatasetMeta(0).data[0]; return { x: (bar.x + bar.base) / 2, y: bar.y } })
        await page.mouse.move(box.x + target.x, box.y + target.y)
        await page.waitForFunction(({ index, expected }) => window.reviewChartJs.Chart.getChart(document.querySelectorAll('canvas')[index]).tooltip.body?.[0]?.lines?.[0] === expected, { index, expected })
      }
      empty = true; large = false
      await page.getByRole('button', { name: '조회', exact: true }).click()
      await page.getByText(/조회 기간에 집계된 판매 기록이 없습니다/).waitFor()
      assert.equal(await page.locator('canvas').count(), 1)
      assert.deepEqual(errors, [])
      await context.close()
      console.log(`${width}px: Chart.js 음수·0 기준점·빈 월·현재 월·단위 분리·동일 이름·이름 갱신·64비트 표/실제 툴팁·반응형 통과`)
    }
  } finally { await browser.close() }
})().catch(error => { console.error(error); process.exitCode = 1 })
