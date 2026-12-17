import assert from 'node:assert/strict'

const list = (items, size) => ({ items, size, totalElements: items.length, page: 0 })

const fixtures = [
  ['소금빵', 42, 15, 60, 3200],
  ['콜드브루', 8, 12, 36, 4500],
  ['버터 크루아상', 26, 10, 32, 3800],
  ['바스크 치즈케이크', 25, 6, 20, 6500],
  ['말차 라떼', 16, 8, 30, 5300],
  ['초콜릿 휘낭시에', 34, 15, 40, 3000],
  ['레몬 파운드', 12, 6, 18, 4200],
  ['우유 식빵', 4, 6, 15, 4600],
  ['복숭아 아이스티', 18, 5, 32, 4000],
  ['얼그레이 스콘', 15, 6, 24, 3600],
  ['시나몬 롤', 18, 8, 24, 4200],
  ['하우스 원두', 4200, 1500, 6000, null, 'G'],
  ['무염 버터', 900, 1000, 5000, null, 'G'],
  ['유기농 밀가루', 13600, 5000, 12000, null, 'G'],
  ['GREEN'.repeat(30), '9223372036854775807', 250, null, null, 'G'],
  ['바닐라 시럽', 2400, 500, 3000, null, 'ML'],
]

/** 대시보드와 품목 목록에서 동일한 품목·재고·변동 API 응답을 사용한다. */
export async function mockItems(page, origin) {
  const items = fixtures.map(([name, , shortageThreshold, overstockThreshold, defaultSaleUnitPrice, baseUnit = 'EA'], index) =>
    ({ name, id: 100 - index, shortageThreshold, overstockThreshold, defaultSaleUnitPrice, baseUnit,
      itemKind: defaultSaleUnitPrice == null ? 'INGREDIENT' : 'RETAIL' }))
  const movements = [
    { type: 'RECEIPT', quantityDelta: 24, occurredAt: '2026-12-16T08:10:00+09:00' },
    { type: 'OTHER_ISSUE', quantityDelta: -1, occurredAt: '2026-12-16T20:30:00+09:00' },
    { type: 'SALE', quantityDelta: -2, occurredAt: '2026-12-17T14:28:00+09:00' },
  ].map((row, index) => ({ ...row, id: index + 1, version: index + 1 }))
  const base = origin + '/api/stores/21/'
  const pattern = base + 'items**'
  const mock = async route => {
    const request = route.request()
    if (request.method() !== 'GET') return route.fallback()
    const path = new URL(request.url()).pathname
    const reply = data => route.fulfill({ json: { code: 'SUCCESS', data } })
    if (path.endsWith('/items')) return reply(list(items, 100))
    const row = items.find(item => path.split('/')[5] === String(item.id))
    if (!row) return route.fallback()
    const stock = { itemId: row.id, version: 3, unit: row.baseUnit, quantity: fixtures[100 - row.id][1] }
    if (path.endsWith('/stock')) return reply(stock)
    if (path.endsWith('/movements')) return reply({ items: movements, stock })
    return reply(row)
  }
  await page.route(pattern, mock)
  return { items, dispose: () => page.unroute(pattern, mock) }
}

/** 품목 표시와 실사 진입에 필요한 조회만 로컬 브라우저에서 응답한다. */
export async function checkItems({ page, origin, shot, noOverflow, staff = false }) {
  const { dispose } = await mockItems(page, origin)
  const base = origin + '/api/stores/21/'
  await page.route(base + 'stocktakes**', route => route.fulfill({ json: { code: 'SUCCESS', data: list([], 20) } }))
  const button = name => page.getByRole('button', { name, exact: true })
  const dialog = page.getByRole('dialog')
  const checkDialog = async () => {
    assert.ok(await dialog.evaluate(node => node.scrollWidth <= node.clientWidth
      && node.getBoundingClientRect().bottom <= innerHeight && node.getBoundingClientRect().top >= 0))
  }
  try {
    await page.goto(origin + '/stores/21/items')
    await page.getByRole('button', { name: /정상 재고.*11/ }).waitFor()
    assert.equal(await page.locator('.item-table tbody tr').count(), 10)
    await page.evaluate(() => document.fonts.ready)
    await noOverflow()
    if (staff) {
      assert.equal(await page.locator('.item-limit').count(), 0)
      await button('소금빵').click()
      await dialog.getByText('3건').waitFor()
      assert.equal(await dialog.getByText(/품목 수정|품목 삭제|부족 기준|과잉 기준/).count(), 0)
      assert.equal(await dialog.getByRole('link', { name: '실사 입력' }).getAttribute('href'), '/stores/21/stocktakes?itemId=100')
      await checkDialog()
      await shot('item-staff')
      await page.keyboard.press('Escape')
      return
    }
    await button('라이트 모드').click()
    await shot('items-light')
    await button('다크 모드').click()
    await shot('items-dark')
    await button('다음').click()
    await button('바닐라 시럽').waitFor()
    await noOverflow()
    await button('GREEN'.repeat(30)).click()
    await dialog.getByText('9,223,372,036,854,775,807g', { exact: true }).waitFor()
    await checkDialog()
    await page.keyboard.press('Escape')
    await dialog.waitFor({ state: 'hidden' })
    await page.getByRole('button', { name: /부족 재고.*3/ }).click()
    assert.equal(await page.locator('.item-table tbody tr').count(), 3)
    await page.getByRole('combobox', { name: '품목 유형' }).selectOption('INGREDIENT')
    assert.equal(await page.locator('.item-table tbody tr').count(), 1)
    await button('무염 버터').waitFor()
    await page.getByRole('button', { name: /전체 품목.*16/ }).click()
    const search = page.getByRole('searchbox', { name: '품목명 검색' })
    await search.fill('소금')
    await button('소금빵').click()
    await dialog.getByText('3건').waitFor()
    await checkDialog()
    await dialog.getByRole('button', { name: '라이트 모드' }).click()
    await shot('item-detail-light')
    await dialog.getByRole('tab', { name: '전체' }).focus()
    await page.keyboard.press('End')
    await dialog.getByRole('tab', { name: '출고', selected: true }).waitFor()
    await dialog.getByRole('button', { name: '다크 모드' }).click()
    assert.equal(await dialog.locator('[aria-selected=true]').textContent(), '출고')
    await dialog.getByText('폐기·분실 출고').waitFor()
    await shot('item-detail-dark')
    await button('품목 수정').click()
    await dialog.getByRole('textbox', { name: '품목명' }).fill('소금빵 변경')
    await dialog.getByRole('button', { name: '라이트 모드' }).click()
    assert.equal(await dialog.getByRole('textbox', { name: '품목명' }).inputValue(), '소금빵 변경')
    await checkDialog()
    await shot('item-edit')
    await button('취소').click()
    await button('품목 삭제').click()
    await page.getByRole('dialog', { name: '품목 삭제' }).waitFor()
    await page.keyboard.press('Escape')
    await page.getByRole('dialog', { name: '소금빵' }).waitFor()
    await page.keyboard.press('Escape')
    await dialog.waitFor({ state: 'hidden' })
    assert.equal(await search.inputValue(), '소금')
    assert.ok(await button('소금빵').evaluate(el => document.activeElement === el))
    await search.fill('원두')
    await button('하우스 원두').click()
    await dialog.getByRole('link', { name: '실사 입력' }).click()
    await page.locator('select[name=itemId]').first().waitFor()
    assert.equal(await page.locator('select[name=itemId]').first().inputValue(), '89')
    await page.getByText('4,200 g', { exact: true }).waitFor()
    await shot('item-stocktake')
  } finally {
    await dispose()
    await page.unroute(base + 'stocktakes**')
  }
}
