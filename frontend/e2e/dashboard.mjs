import assert from 'node:assert/strict'
import { recentMonths } from '../src/pages/stores/dashboardState.js'
import { initialTurnoverRange } from '../src/pages/stores/turnoverState.js'
import { mockItems } from './items.mjs'

const revenue = [9420000, 7850000, 10800000, 9590000, 12800000, 9249600]
const quantities = [441, 360, 314, 214, 184, 173, 142, 118, 84, 62, 31]
const averages = [50.5, 33.4, 41.1, 36.3, 28.7, 35.9]

/** 현재와 전년의 기간을 따로 처리하고 응답 배열을 역순으로 돌려준다. */
function monthly(url, items) {
  const { fromMonth, toMonth } = recentMonths()
  const start = url.searchParams.get('fromMonth') ?? fromMonth
  const end = url.searchParams.get('toMonth') ?? toMonth
  const previous = end < fromMonth
  const months = []
  for (let month = start; month <= end;) {
    const index = months.length % revenue.length
    const sold = quantities.length - [2, 1, 3, 2, 0, 1][index]
    const itemSales = items.slice(0, sold).map(({ id, name, baseUnit }, i) =>
      ({ itemId: id, itemName: name, unit: baseUnit, quantity: quantities[i] - (previous ? 21 : 0) }))
    const negative = month === '2026-09' || month === '2025-09'
    if (negative) itemSales[0].quantity = month === '2026-09' ? -1 : -10
    const amount = negative ? (month === '2026-09' ? -113100 : -45000) : revenue[index] - (previous ? 3100000 : 0)
    months.push({ month, revenue: amount, itemSales })
    const [year, number] = month.split('-').map(Number)
    month = new Date(Date.UTC(year, number, 1)).toISOString().slice(0, 7)
  }
  return { months: months.reverse() }
}

/** 실제 모드에 적용된 공통 문구와 차트 두 계열의 배경 대비를 확인한다. */
async function checkContrast(page) {
  const lightness = await page.evaluate(() => {
    const css = getComputedStyle(document.documentElement)
    const context = document.createElement('canvas').getContext('2d')
    const tokens = ['surface', 'canvas', 'ink', 'muted', 'accent', 'primary', 'on-primary', 'plot', 'plot-previous']
    return Object.fromEntries(tokens.map(name => {
      context.fillStyle = css.getPropertyValue('--color-' + name)
      context.fillRect(0, 0, 1, 1)
      const [red, green, blue] = Array.from(context.getImageData(0, 0, 1, 1).data, byte => {
        const value = byte / 255
        return value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4
      })
      return [name, red * 0.2126 + green * 0.7152 + blue * 0.0722]
    }))
  })
  const check = (text, background, minimum) => {
    const a = lightness[text]
    const b = lightness[background]
    const ratio = (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05)
    assert.ok(ratio >= minimum, text + ' / ' + background + ' ' + ratio.toFixed(2))
  }
  for (const text of ['ink', 'muted', 'accent']) {
    check(text, 'canvas', 4.5)
    check(text, 'surface', 4.5)
  }
  check('on-primary', 'primary', 4.5)
  for (const bar of ['plot', 'plot-previous']) check(bar, 'surface', 3)
}

/** 월별 비교, 모드, 순위·회전율 상세, 점주 마감과 권한 있는 점원의 업무 동선을 검증한다. */
export async function checkDashboard({ page, origin, width, shot, noOverflow, staff = false }) {
  const { items, dispose } = await mockItems(page, origin)
  const base = origin + '/api/stores/21/'
  const pattern = base + '**'
  const closures = []
  const rates = []
  let closed = false
  const mock = async route => {
    const request = route.request()
    const url = new URL(request.url())
    const reply = data => route.fulfill({ json: { code: 'SUCCESS', data } })
    if (url.pathname.endsWith('/dashboard')) return reply(monthly(url, items))
    if (url.pathname.endsWith('/closure')) {
      closures.push(request.method())
      if (request.method() === 'PUT') closed = request.postDataJSON().closed
      return reply({ businessDate: url.pathname.split('/')[5], closed, closedAt: null })
    }
    if (url.pathname.endsWith('/turnover')) {
      const id = Number(url.pathname.split('/')[5])
      rates.push(id)
      const index = 100 - id
      const average = averages[index] ?? 94
      const quantity = quantities[index] ?? 38
      const ingredient = items[index].itemKind === 'INGREDIENT'
      return reply({ itemId: id, turnover: index === 6 ? null : Number((quantity / average).toFixed(2)),
        unavailableReason: index === 6 ? 'NO_CLOSING_STOCK_DATA' : null, unit: items[index].baseUnit,
        averageClosingStock: index === 6 ? null : average, numerator: quantity,
        netSales: ingredient ? 0 : quantity, consumptionIssues: ingredient ? quantity : 0 })
    }
    return route.fallback()
  }
  await page.route(pattern, mock)
  const button = name => page.getByRole('button', { name, exact: true })
  const dialog = page.getByRole('dialog')
  const table = page.getByRole('table', { name: '품목별 재고 회전율' })
  const combo = name => page.getByRole('combobox', { name, exact: true })
  const period = page.getByRole('button', { name: /월별 운영 조회/ })
  const close = async () => {
    assert.ok(await dialog.evaluate(el => el.clientWidth >= el.scrollWidth))
    await page.keyboard.press('Escape')
    await dialog.waitFor({ state: 'hidden' })
  }
  try {
    await page.goto(origin + '/stores/21/dashboard')
    await page.locator('canvas').waitFor()
    await page.locator('.dashboard-legend span').nth(1).waitFor()
    await table.getByText('8.73회').waitFor()
    assert.equal(await table.locator('tbody tr').count(), 6)
    assert.equal(await page.locator('.dashboard-ranking li').count(), 5)
    assert.equal(await page.getByRole('link', { name: /판매 품목.*10개/ }).getAttribute('href'), '/stores/21/sales')
    await page.evaluate(() => document.fonts.ready)
    await noOverflow()
    assert.ok(await page.locator('.dashboard-plot').evaluate(node => node.clientWidth >= node.scrollWidth))
    assert.ok(await page.locator('.dashboard-metric strong').first().evaluate(node =>
      node.offsetHeight < parseFloat(getComputedStyle(node).lineHeight) * 1.5))
    if (staff) {
      assert.equal(await button('소비 입력 마감').count(), 0)
      await table.getByRole('button', { name: '소금빵', exact: true }).click()
      await dialog.getByText('3건').waitFor()
      assert.equal(await dialog.getByText(/품목 수정|품목 삭제|부족 기준/).count(), 0)
      assert.equal(await dialog.getByRole('link', { name: '실사 입력' }).getAttribute('href'), '/stores/21/stocktakes?itemId=100')
      await close()
      assert.deepEqual(closures, [])
      return
    }
    if (width >= 1024) await page.setViewportSize({ width, height: 1040 })
    for (const [name, mode] of [['라이트', 'light'], ['다크', 'dark']]) {
      await button(name + ' 모드').click()
      await page.waitForFunction(() => {
        const canvas = document.querySelector('canvas')
        const style = getComputedStyle(canvas)
        const bars = new Set(['--color-plot', '--color-plot-previous'].map(name =>
          Number.parseInt(style.getPropertyValue(name).trim().slice(1), 16)))
        const pixels = canvas.getContext('2d').getImageData(0, 0, canvas.width, canvas.height).data
        for (let i = 0; i < pixels.length; i += 4) {
          if (pixels[i + 3] === 255) bars.delete(pixels[i] * 65536 + pixels[i + 1] * 256 + pixels[i + 2])
          if (!bars.size) return true
        }
        return false
      })
      assert.equal(await page.locator('html').getAttribute('data-theme'), mode)
      await checkContrast(page)
      await noOverflow()
      await shot('dashboard-' + mode)
    }
    await page.setViewportSize({ width, height: 850 })
    assert.deepEqual(rates.sort(), items.slice(0, 6).map(item => item.id).sort())
    await period.click()
    const start = dialog.locator('[type=month]').first()
    const end = dialog.locator('[type=month]').last()
    await start.fill('2026-09')
    await end.fill('2026-08')
    await dialog.getByRole('button', { name: '조회', exact: true }).click()
    await dialog.getByText(/시작 월과 종료 월을 함께/).waitFor()
    await dialog.getByRole('button', { name: '라이트 모드' }).click()
    assert.equal(await start.inputValue(), '2026-09')
    await end.fill('2026-12')
    await dialog.getByRole('button', { name: '조회', exact: true }).click()
    await page.getByText('2026. 09 – 12').waitFor()
    await page.getByText(/월별 매출·순판매량.*2026-09.*2026-12/).waitFor()
    const turnoverRange = initialTurnoverRange()
    await page.getByText(`회전율 집계 기간 ${turnoverRange.fromDate} ~ ${turnoverRange.toDate}`).waitFor()
    for (const title of ['등록 품목', '재고 부족']) {
      await page.getByRole('link', { name: new RegExp(title + '.*현재 기준') }).waitFor()
    }
    const negativeHint = page.getByText(/0선 아래.*정정·취소.*순감소/)
    await negativeHint.waitFor()
    const september = dialog.getByRole('table', { name: '전년 동월 비교' }).getByRole('row').filter({ hasText: '2026-09' })
    await button('상세 표').click()
    await september.getByText('-45,000', { exact: true }).waitFor()
    assert.deepEqual(await september.locator('td').allTextContents(), ['-113,100', '-45,000'])
    await close()
    const series = combo('매출 또는 품목별 순판매량')
    await series.selectOption({ label: '소금빵 순판매량 (개)' })
    await negativeHint.waitFor()
    await combo('판매 순위 기준 단위').selectOption('G')
    await page.getByText(/선택한 단위/).waitFor()
    await button('다크 모드').click()
    assert.equal(await series.inputValue(), '0')
    assert.equal(await combo('판매 순위 기준 단위').inputValue(), 'G')
    await button('상세 표').click()
    await dialog.getByText('소금빵 순판매량', { exact: true }).waitFor()
    assert.deepEqual(await september.locator('td').allTextContents(), ['-1', '-10'])
    assert.equal(await dialog.locator('tbody tr').count(), 4)
    await dialog.locator('summary').click()
    await dialog.getByRole('region', { name: '월별 통계 표' }).waitFor()
    await shot('dash-data')
    await close()
    await period.click()
    await dialog.getByRole('button', { name: '최근 6개월' }).click()
    await page.getByRole('button', { name: /소금빵.*441개/ }).click()
    await dialog.getByText('3건').waitFor()
    await dialog.getByRole('tab', { name: '입고' }).click()
    await dialog.getByRole('tabpanel').getByText('입고').waitFor()
    await dialog.getByRole('tab', { name: '출고' }).click()
    await dialog.getByRole('button', { name: '라이트 모드' }).click()
    await dialog.getByRole('tabpanel').getByText('폐기·분실 출고').waitFor()
    await shot('dash-item')
    await close()
    await button('다음').click()
    await table.getByText('산출 불가').click()
    await dialog.getByText(/마감 재고가 없습니다/).waitFor()
    await dialog.getByLabel('회전율 시작일').fill('2020-01-01')
    await dialog.getByRole('button', { name: '다크 모드' }).click()
    assert.equal(await dialog.getByLabel('회전율 시작일').inputValue(), '2020-01-01')
    await shot('dash-rate')
    await close()
    await combo('회전율 품목 유형').selectOption('INGREDIENT')
    assert.equal(await table.locator('tbody tr').count(), 5)
    await noOverflow()
    await button('소비 입력 마감').click()
    await dialog.getByRole('button', { name: '소비 입력 마감' }).click()
    await dialog.getByRole('button', { name: '소비 마감 해제' }).waitFor()
    await shot('dash-closure')
    await dialog.getByRole('button', { name: '소비 마감 해제' }).click()
    await dialog.getByRole('button', { name: '소비 입력 마감' }).waitFor()
    await close()
    assert.deepEqual(closures, ['GET', 'PUT', 'PUT'])
    await page.getByRole('link', { name: /재고 부족/ }).click()
    await page.getByRole('button', { name: /부족 재고.*3/ }).waitFor()
    assert.equal(await combo('재고 상태').inputValue(), 'low')
    assert.equal(await page.locator('.item-table tbody tr').count(), 3)
  } finally {
    await page.unroute(pattern, mock)
    await dispose()
  }
}
