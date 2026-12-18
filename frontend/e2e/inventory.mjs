import assert from 'node:assert/strict'
import { checkCurrentMenu } from './navigation.mjs'

const catalog = [
  ['소금빵', 42, 'EA', 3200], ['버터 크루아상', 26, 'EA', 3800], ['콜드브루', 8, 'EA', 4500],
  ['하우스 원두', 4200, 'G'], ['우유', 2400, 'ML'], ['바스크 치즈케이크', 25, 'EA', 6500],
]
const items = catalog.map(([name, , baseUnit, defaultSaleUnitPrice], index) =>
  ({ id: index + 1, name, baseUnit, defaultSaleUnitPrice, itemKind: defaultSaleUnitPrice ? 'RETAIL' : 'INGREDIENT' }))
const date = time => '2026-12-17T' + time + ':00+09:00'
const sales = [[1, 2, '14:28'], [2, 3, '13:42'], [3, 1, '12:58'], [6, 2, '11:42']].map(([itemId, quantity, at], i) => {
  const amount = items[itemId - 1].defaultSaleUnitPrice * quantity
  return { id: 31 + i, soldAt: date(at), itemId, quantity, effectiveQuantity: quantity, amount, effectiveAmount: amount, cancelled: false }
})
const received = [
  { id: 71, receivedAt: date('08:10'), cancelled: false, items: [
    { itemId: 4, lineId: 1, quantity: 1000, effectiveQuantity: 1000 }, { itemId: 5, lineId: 2, quantity: 500, effectiveQuantity: 500 },
  ] },
  { id: 72, receivedAt: date('07:30'), cancelled: false, items: [{ itemId: 1, lineId: 3, quantity: 25, effectiveQuantity: 25 }] },
]
const counted = [{ id: 88, countedAt: date('08:55'), countedQuantity: 21, itemId: 3, expectedVersion: 4 }]
const result = rows => ({ items: rows, totalElements: rows.length, page: 0, size: 20 })

/** 판매·출고 화면에서 공통 버튼과 링크의 마우스 반응 및 실제 키보드 포커스를 확인한다. */
async function checkControls(page) {
  const form = page.locator('.entry-actions')
  const appearance = locator => locator.evaluate(element => {
    const style = getComputedStyle(element)
    return [style.backgroundColor, style.color, style.textDecorationLine]
  })
  for (const control of [form.locator('button[type=submit]'), form.getByRole('button', { name: '초기화' }),
    page.getByRole('link', { name: /점포 전환/ })]) {
    await page.mouse.move(0, 0)
    const original = await appearance(control)
    await control.hover()
    assert.equal(await control.evaluate(element => getComputedStyle(element).cursor), 'pointer')
    assert.notDeepEqual(await appearance(control), original)
    await control.focus()
    await page.keyboard.press('Shift+Tab')
    await page.keyboard.press('Tab')
    assert.ok(await control.evaluate(element => element.matches(':focus-visible')
      && parseFloat(getComputedStyle(element).outlineWidth) > 0))
  }
  await page.mouse.move(0, 0)
  await page.evaluate(() => document.activeElement.blur())
}

/** 모의 점포의 저장 요청과 읽기 권한을 확인하고, 모든 화면 폭에서 같은 입력을 재현한다. */
export async function checkInventory({ page, origin, shot, noOverflow, staff = false }) {
  const writes = []
  const invalid = []
  const pattern = /\/api\/stores\/21\/(items|sales|issues|stocktakes|receipts)(?:[/?]|$)/
  const balances = catalog.map(([, quantity, unit], i) => ({ itemId: i + 1, quantity, unit, version: 5 }))
  const mock = async route => {
    const request = route.request()
    const url = new URL(request.url())
    if (url.origin !== origin) return route.fallback()
    const [, , , , type, id, , movements] = url.pathname.split('/')
    const reply = data => route.fulfill({ json: { code: 'SUCCESS', data } })
    if (request.method() === 'POST') {
      const body = request.postDataJSON()
      writes.push([type, body])
      if (type === 'receipts') {
        if (!request.headers()['idempotency-key']) invalid.push('입고 요청 키 누락')
        return reply({ id: 71, stocks: body.items.map(line => balances[line.itemId - 1]) })
      }
      const stock = balances[body.itemId - 1]
      stock.quantity = body.countedQuantity ?? stock.quantity - body.quantity
      stock.version++
      return reply({ id: 81, stock })
    }
    if (type === 'items' && !id) return reply(result(items))
    if (type === 'items' && !movements) return reply(balances[id - 1])
    if (type === 'items' && !staff) return reply({ stock: balances[id - 1], items: [
      { id: 12, type: 'OTHER_ISSUE', quantityDelta: -50, occurredAt: date('08:20'), version: 3 },
      { id: 13, type: 'SALE', quantityDelta: -1, occurredAt: date('09:20'), version: 4 },
      { id: 14, type: 'CONSUMPTION_ISSUE', quantityDelta: -200, occurredAt: date('11:20'), version: 5 },
    ] })
    if (type === 'receipts') return reply(id ? received.find(row => row.id === Number(id)) : result(received))
    if (!staff && type === 'sales') return reply(id ? sales.find(row => row.id === Number(id)) : result(sales))
    if (!staff && type === 'stocktakes') return reply(result(counted))
    invalid.push(request.url())
    return route.abort()
  }
  const button = name => page.getByRole('button', { name, exact: true })
  const field = name => page.locator('.entry-form [name="' + name + '"]').first()
  const dialog = page.getByRole('dialog')
  const mode = async dark => button(dark ? '다크 모드' : '라이트 모드').click()
  const role = staff ? 'staff' : 'owner'
  async function open(route, title) {
    await page.goto(origin + '/stores/21/' + route)
    await page.getByRole('heading', { name: title + ' 입력', exact: true }).waitFor()
    await field(route === 'receipts' ? 'receivedAt' : 'itemId').waitFor()
    await checkCurrentMenu(page, '/stores/21/' + route)
    await page.evaluate(() => document.fonts.ready)
    if (route !== 'receipts') await page.locator('.entry-balance strong').first().getByText('42 개').waitFor()
    const solo = staff && route !== 'receipts'
    const history = page.locator('.entry-history')
    if (solo) assert.equal(await history.count(), 0)
    else await history.locator('tbody tr').first().waitFor()
    const [area, titleBox, card] = await Promise.all(['main', '.inventory-entry h1', '.entry-card'].map(selector =>
      page.locator(selector).first().boundingBox()))
    if (solo) {
      assert.ok(Math.abs(card.x + card.width / 2 - area.x - area.width / 2) < 1)
      assert.ok(Math.abs(titleBox.x - card.x) < 1)
      if (page.viewportSize().width >= 806) assert.ok(card.width <= 631)
      else assert.ok(card.width >= area.width - 35)
    } else {
      const list = await history.boundingBox()
      if (page.viewportSize().width >= 806) assert.ok(list.x > card.x + card.width && Math.abs(card.y - list.y) < 1)
      else assert.ok(list.y >= card.y + card.height)
    }
    await noOverflow()
  }
  async function capture(name) {
    if (!staff && /^(sales|issues)-/.test(name)) await checkControls(page)
    await noOverflow()
    await page.evaluate(() => window.scrollTo(0, 0))
    await shot('entry-' + role + '-' + name)
  }
  async function save(title) {
    const before = writes.length
    await button(title + ' 저장').click()
    await page.getByRole('dialog', { name: title + ' 저장 확인' }).waitFor()
    assert.equal(writes.length, before)
    assert.equal(await page.locator('.entry-actions button[type=submit]').textContent(), title + ' 저장')
    await button('저장').click()
    await page.waitForFunction(() => !document.querySelector('dialog:not(.detail-dialog)[open]'))
  }
  async function detail(title) {
    await page.locator('.entry-table button').first().click()
    await page.getByRole('dialog', { name: new RegExp(title + ' 상세') }).waitFor()
    await dialog.locator('.entry-facts').first().waitFor()
    assert.ok(await dialog.evaluate(el => el.scrollWidth <= el.clientWidth))
  }
  await page.route(pattern, mock)
  try {
    await open('sales', '판매')
    await field('quantity').fill('2')
    assert.equal(await field('amount').inputValue(), '6400')
    assert.match(await page.locator('.entry-balance').textContent(), /40 개/)
    await mode(false)
    await capture('sales-light')
    await mode(true)
    await capture('sales-dark')
    if (!staff) {
      await detail('판매')
      await dialog.getByText('판매 정정', { exact: true }).first().click()
      await dialog.locator('textarea').first().fill('수량 재확인')
      await dialog.getByRole('button', { name: '라이트 모드' }).click()
      assert.equal(await dialog.locator('textarea').first().inputValue(), '수량 재확인')
      await shot('sale-detail')
      await page.keyboard.press('Escape')
      await page.locator('.entry-filters summary').click()
      await page.locator('[name="fromDate"]').fill('2026-12-01')
      await button('조회').click()
      await page.locator('.entry-table').waitFor()
      await mode(true)
      assert.equal(await page.locator('[name="fromDate"]').inputValue(), '2026-12-01')
      await capture('filters')
    }
    await field('amount').fill('')
    await button('판매 저장').click()
    await dialog.getByText('0원', { exact: true }).waitFor()
    assert.match(await dialog.textContent(), /실제 판매 금액 0원/)
    if (!staff) await shot('sale-confirm')
    await page.keyboard.press('Escape')
    await page.waitForFunction(() => document.activeElement === document.querySelector('.entry-form button[type=submit]'))
    assert.equal(writes.length, 0)
    assert.equal(await field('quantity').inputValue(), '2')
    await save('판매')
    await page.getByText(/판매를 저장하고/).waitFor()
    assert.deepEqual(writes.pop(), ['sales', { itemId: 1, quantity: 2, amount: null }])
    balances[0] = { itemId: 1, quantity: 42, version: 5, unit: 'EA' }

    await open('issues', '출고')
    await field('itemId').selectOption('4')
    await page.getByText('4,200 g', { exact: true }).waitFor()
    await field('quantity').fill('4201')
    assert.ok(await button('출고 저장').isDisabled())
    assert.equal(await button('출고 저장').evaluate(element => getComputedStyle(element).cursor), 'not-allowed')
    await field('quantity').fill('250')
    assert.match(await page.locator('.entry-balance').textContent(), /3,950 g/)
    await capture('issues-dark')
    await field('loss').check()
    await mode(false)
    assert.ok(await field('loss').isChecked())
    await capture('issues-light')
    if (!staff) {
      assert.equal(await page.locator('.entry-table tbody tr').count(), 2)
      await detail('출고')
      await page.keyboard.press('Escape')
    }
    await save('출고')
    await page.getByText(/출고를 저장하고/).waitFor()
    assert.deepEqual(writes.pop(), ['issues', { itemId: 4, quantity: 250, loss: true }])
    assert.equal(await field('loss').isChecked(), false)

    await open('stocktakes', '실사')
    await field('itemId').selectOption('3')
    await page.getByText('8 개', { exact: true }).waitFor()
    await field('countedQuantity').fill('10')
    assert.match(await page.locator('.entry-balance').textContent(), /\+2 개/)
    await capture('stocktakes-light')
    await mode(true)
    await capture('stocktakes-dark')
    if (!staff) {
      await detail('실사')
      await page.keyboard.press('Escape')
    }
    await field('countedQuantity').fill('0')
    await save('실사')
    await page.getByText(/실사를 저장했습니다/).waitFor()
    assert.deepEqual(writes.pop(), ['stocktakes', { itemId: 3, countedQuantity: 0, expectedVersion: 5 }])

    await open('receipts', '실입고')
    await field('receivedAt').fill('2026-12-17T08:10')
    await field('items[0].itemId').selectOption('4')
    await field('items[0].quantity').fill('1000')
    await button('품목 추가').click()
    await field('items[1].itemId').selectOption('5')
    await field('items[1].quantity').fill('500')
    await page.getByText('2,400 mL', { exact: true }).waitFor()
    await capture('receipts-dark')
    await mode(false)
    await capture('receipts-light')
    await detail('실입고')
    assert.equal(await dialog.locator('summary').count(), staff ? 0 : 3)
    await shot('receipt-detail-' + role)
    await page.keyboard.press('Escape')
    await save('실입고')
    await dialog.locator('.entry-facts').first().waitFor()
    assert.deepEqual(writes.pop(), ['receipts', { receivedAt: '2026-12-17T08:10:00+09:00',
      items: [{ itemId: 4, quantity: 1000 }, { itemId: 5, quantity: 500 }] }])
    await page.keyboard.press('Escape')
    assert.equal(await field('items[0].quantity').inputValue(), '')
    assert.deepEqual(invalid, [])
  } finally {
    await page.unroute(pattern, mock)
  }
}
