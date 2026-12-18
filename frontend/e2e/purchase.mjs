import assert from 'node:assert/strict'
import { mockItems } from './items.mjs'

const settings = {
  lookbackDays: 28, coverageDays: 7, leadTimeDays: 2, shelfLifeDays: 21, forecastBasis: 'DAILY_AVERAGE',
  safetyStockBasis: 'DAILY_CONSUMPTION_PERCENT', safetyStockRate: 0.4, minimumOrderQuantity: 500, orderMultiple: 500,
}

/** 발주와 거래처 변경은 메모리에만 반영하고 추천은 산정 당시 응답을 고정한다. */
async function mockPurchase(page, origin) {
  const { items, dispose } = await mockItems(page, origin)
  const suppliers = [
    ['서울 제과유통', '0212345678'], ['한결 로스터스', 'sales@example.com'], ['바른 유업', '01012345678'],
    ['다온 식자재', null], ['서울 제과유통', '물류팀 · 내선 203'],
  ].map(([name, contact], i) => ({ id: i + 1, name, contact }))
  const order = (id, body) => ({
    ...body, id, supplierName: suppliers.find(row => row.id === body.supplierId).name,
    items: body.items.map(line => {
      const item = items.find(row => row.id === line.itemId)
      return { ...line, itemName: item.name, baseUnit: item.baseUnit }
    }),
  })
  const orders = [
    [1, [[87, 12000], [88, 4500]]], [2, [[89, 6000]]], [3, [[88, 2500]]], [4, [[85, 2000], [87, 10000]]],
    [1, [[87, 20000]]], [2, [[89, 3500]]],
  ].map(([supplierId, lines], i) => order(i + 1, {
    supplierId, orderedOn: '2026-12-' + (16 - i), items: lines.map(([itemId, quantity]) => ({ itemId, quantity })),
  }))
  const writes = []
  const past = {
    id: 7, itemId: 77, itemName: '하우스 원두', itemDeletedAt: '2026-12-12T05:00:00Z',
    calculatedAt: '2026-12-01T05:21:00Z', expectedReceiptOn: '2026-12-02', targetMonth: '2027-01',
    recommendedQuantity: 1200, unit: 'G', sourceType: 'STORE_HISTORY', dayTypeDemands: [],
    warnings: ['PRE_RECEIPT_SHORTAGE'], explanation: '저장 당시 소비량 기준입니다.', aiExplanation: null,
    calculation: { currentStock: 100, expectedCoverageConsumption: 1200, expectedAvailableStock: 0,
      safetyStock: 0, observedDays: 20, receiptCount: 3, settings: { ...settings, coverageDays: 3 }, sourceKey: null },
  }
  const pattern = origin + '/api/**'
  const mock = route => {
    const request = route.request()
    const { pathname, searchParams } = new URL(request.url())
    const reply = data => route.fulfill({ json: { code: 'SUCCESS', data } })
    if (pathname.endsWith('/items/89/reorder-settings')) return reply(settings)
    const method = request.method()
    if (pathname.endsWith('/items/89/order-trend')) return reply({ unit: 'G', actualOrders: [
      { month: searchParams.get('fromMonth'), quantity: 0 }, { month: searchParams.get('toMonth'), quantity: 3500 },
    ] })
    if (pathname.endsWith('/recommendations/items')) return reply({
      items: [{ itemId: past.itemId, itemName: past.itemName, itemDeletedAt: past.itemDeletedAt, baseUnit: past.unit }],
      size: 20, page: 0, totalElements: 1,
    })
    if (pathname.endsWith('/recommendations/7')) return reply(past)
    if (pathname === '/api/stores/21/recommendations' && method === 'GET') {
      return reply({ items: [past], size: 20, page: 0, totalElements: 1 })
    }
    if (pathname === '/api/stores/21/recommendations' && method === 'POST') {
      const body = request.postDataJSON()
      writes.push({ pathname, method, body })
      return reply({
        ...body, id: 8, calculatedAt: '2026-12-17T05:21:00Z', targetMonth: '2027-01',
        recommendedQuantity: 2500, unit: 'G', sourceType: 'STORE_HISTORY',
        dayTypeDemands: [{ dayType: 'WEEKDAY', estimatedQuantity: 14910 }, { dayType: 'WEEKEND', estimatedQuantity: 8400 },
          { dayType: 'PUBLIC_HOLIDAY', estimatedQuantity: 930 }],
        warnings: [], explanation: '최근 28일의 매장 소비 이력과 예정 입고일의 가용재고를 기준으로 산정했습니다.',
        aiExplanation: '발주 단위 500g에 맞춘 수량입니다. 입고 전까지 원두 소모량을 확인하세요.',
        calculation: { currentStock: 4200, expectedCoverageConsumption: 4900, expectedAvailableStock: 2800,
          safetyStock: 280, observedDays: 28, receiptCount: 4, settings, sourceKey: null },
      })
    }
    const match = /^\/api\/(suppliers|stores\/21\/orders)(?:\/(\d+))?$/.exec(pathname)
    if (!match) return route.fallback()
    const rows = match[1] === 'suppliers' ? suppliers : orders
    const id = match[2] ? Number(match[2]) : rows.length + 1
    const index = rows.findIndex(row => row.id === id)
    if (method === 'GET') {
      if (match[2]) return reply(rows[index])
      const item = searchParams.get('itemId')
      const filtered = item ? rows.filter(row => row.items.some(line => String(line.itemId) === item)) : rows
      return reply({ items: filtered, size: Number(searchParams.get('size')), page: 0, totalElements: filtered.length })
    }
    const body = request.postDataJSON()
    writes.push({ pathname, method, body })
    if (method === 'DELETE') {
      rows.splice(index, 1)
      return route.fulfill({ status: 204 })
    }
    const value = rows === orders ? order(id, body) : { ...body, id }
    if (method === 'POST') rows.unshift(value)
    else rows[index] = value
    return reply(value)
  }
  await page.route(pattern, mock)
  return { writes, dispose: async () => { await page.unroute(pattern, mock); await dispose() } }
}

/** 발주 본문과 점포 메뉴에서 추천으로 이동하고 방문 기록과 현재 표시가 일치하는지 확인한다. */
async function checkRecommendationLinks(page, origin, width, capture) {
  const mobile = width < 1024
  const menu = page.getByRole('navigation', { name: mobile ? '모바일 점포 메뉴' : '점포 메뉴', exact: true })
  const openMenu = async () => {
    if (mobile) await page.getByRole('button', { name: '점포 메뉴 열기' }).click()
  }
  const screen = async (path, title) => {
    await page.getByRole('heading', { level: 1, name: title, exact: true }).waitFor()
    assert.equal(page.url(), origin + '/stores/21/' + path)
    await openMenu()
    assert.equal(await menu.locator('a[aria-current=page]').getAttribute('href'), '/stores/21/' + path)
    if (mobile) await page.getByRole('button', { name: '메뉴 닫기' }).click()
  }
  await page.goto(origin + '/stores/21/orders')
  await page.getByRole('main').getByRole('link', { name: '발주 추천' }).click()
  await screen('recommendations', '발주 추천')
  await page.reload()
  await screen('recommendations', '발주 추천')
  await page.goBack()
  await screen('orders', '발주')
  await page.goForward()
  await screen('recommendations', '발주 추천')
  await page.getByRole('link', { name: '발주 기록 보기' }).click()
  await screen('orders', '발주')
  await openMenu()
  await menu.getByRole('link', { name: '발주 추천', exact: true }).click()
  await screen('recommendations', '발주 추천')
  const history = () => screen('recommendations/history', '추천 이력')
  await page.getByRole('main').getByRole('link', { name: '추천 이력' }).click()
  await history()
  await page.reload()
  await history()
  await page.goBack()
  await screen('recommendations', '발주 추천')
  await page.goForward()
  await history()
  await page.getByRole('link', { name: '발주 추천으로 돌아가기' }).click()
  await screen('recommendations', '발주 추천')
  await openMenu()
  await menu.getByRole('link', { name: '추천 이력', exact: true }).click()
  await history()
  const date = page.locator('[name="fromDate"]')
  await date.fill('2026-12-01')
  await page.locator('.recommendation-filters select').selectOption('77')
  await page.getByRole('button', { name: '라이트 모드' }).click()
  await page.locator('.recommendation-search p').filter({ hasText: /선택한 품목.*삭제됨.*2:00:00/ }).waitFor()
  await page.getByRole('heading', { name: /하우스 원두.*삭제됨/ }).waitFor()
  await capture('history-light')
  await page.getByRole('button', { name: '상세 보기' }).click()
  const detail = page.locator('.recommendation-summary')
  await detail.getByText('1,200 g').waitFor()
  assert.match(await detail.textContent(), /3일 기준/)
  await history()
  await page.getByRole('button', { name: '다크 모드' }).click()
  assert.equal(await date.inputValue(), '2026-12-01')
  assert.equal(await page.locator('.recommendation-filters select').inputValue(), '77')
  await detail.getByText('1,200 g').waitFor()
  await capture('history-dark')
  await page.getByRole('button', { name: '상세 닫기' }).click()
  // 자동화 브라우저의 방문 기록 캐시 설정과 무관하게 복원 이벤트를 검증한다.
  await page.evaluate(() => {
    localStorage.setItem('stockflow.selected-store.12', '22')
    window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true }))
  })
  await page.getByRole('heading', { name: '점포 선택', level: 1 }).waitFor()
  assert.equal(page.url(), origin + '/stores')
  assert.equal(await page.locator('.recommendation-record').count(), 0)
  await page.evaluate(() => localStorage.setItem('stockflow.selected-store.12', '21'))
  await page.goto(origin + '/stores/21/recommendations/history')
  await history()
  await openMenu()
  await menu.getByRole('link', { name: '발주 추천', exact: true }).click()
  await screen('recommendations', '발주 추천')
}

/** 창을 전환하거나 모드를 바꿔도 작성 중인 발주와 산정 결과가 유지되는지 검증한다. */
export async function checkPurchase({ page, origin, width, shot, noOverflow }) {
  const { writes, dispose } = await mockPurchase(page, origin)
  const button = name => page.getByRole('button', { name, exact: true })
  const dialog = page.locator('dialog.detail-dialog[open]')
  const save = async scope => {
    await scope.getByRole('button', { name: '발주 저장', exact: true }).click()
    await button('저장').click()
  }
  const fit = async () => {
    await noOverflow()
    assert.ok(await dialog.evaluate(node => node.scrollWidth <= node.clientWidth && node.offsetHeight <= innerHeight))
  }
  const capture = async name => {
    await page.evaluate(() => { window.scrollTo(0, 0); return document.fonts.ready })
    await noOverflow()
    await shot('purchase-' + name)
  }
  try {
    await page.goto(origin + '/stores/21/orders')
    const form = page.locator('form[aria-label="발주 등록"]')
    const quantity = form.locator('[name="items[0].quantity"]')
    await form.locator('select[name="supplierId"]').selectOption('1')
    await form.locator('[name="items[0].itemId"]').selectOption('88')
    await quantity.fill('3500')
    await button('품목 추가').click()
    const second = form.locator('[name="items[1].itemId"]')
    assert.ok(await second.locator('option[value="88"]').isDisabled())
    await second.selectOption('87')
    await form.locator('[name="items[1].quantity"]').fill('15000')
    await form.getByText('13,600 g').waitFor()
    await page.locator('.order-record').first().waitFor()
    const columns = await page.locator('.entry-columns').evaluate(node => getComputedStyle(node).gridTemplateColumns.split(' ').length)
    if (width === 1440 || width <= 390) assert.equal(columns, width === 1440 ? 2 : 1)
    await button('라이트 모드').click()
    await capture('orders-light')
    assert.ok(await page.locator('.order-record .order-lines strong').evaluateAll(values =>
      values.every(value => value.offsetHeight <= Math.ceil(parseFloat(getComputedStyle(value).lineHeight)))))
    await button('다크 모드').click()
    await capture('orders-dark')
    await button('발주 저장').click()
    await button('저장').waitFor()
    await page.keyboard.press('Escape')
    assert.equal(writes.length, 0)

    await page.locator('.order-record .entry-open').first().click()
    await button('발주 수정').click()
    await dialog.locator('[name="items[0].quantity"]').fill('9000')
    await fit()
    await shot('edit-order')
    await save(dialog)
    await dialog.getByText('9,000g').waitFor()
    await page.keyboard.press('Escape')
    assert.equal(await quantity.inputValue(), '3500')
    await save(form)
    await page.getByText('발주 등록을 완료했습니다.').waitFor()
    assert.equal(await quantity.inputValue(), '')
    assert.deepEqual(writes.map(row => row.method), ['PUT', 'POST'])
    assert.deepEqual(writes[1].body.items, [{ itemId: 88, quantity: 3500 }, { itemId: 87, quantity: 15000 }])
    await page.locator('.entry-filters summary').click()
    await page.locator('.entry-filters select').selectOption('89')
    await button('조회').click()
    await page.getByText('총 2건', { exact: true }).waitFor()
    await noOverflow()

    await page.getByRole('link', { name: '거래처 관리', exact: true }).click()
    await page.locator('.supplier-list').waitFor()
    await button('라이트 모드').click()
    await capture('suppliers-light')
    await button('서울 제과유통 · 02-1234-5678 수정').click()
    const contact = dialog.locator('[name="contact"]')
    await contact.fill('01011112222')
    await dialog.getByRole('button', { name: '다크 모드' }).click()
    assert.equal(await contact.inputValue(), '010-1111-2222')
    await fit()
    await shot('edit-supplier')
    await button('거래처 저장').click()
    await dialog.getByText('010-1111-2222').waitFor()
    await page.keyboard.press('Escape')
    await button('거래처 등록').click()
    await dialog.locator('[name="name"]').fill('겨울상회')
    await contact.fill('영업부 내선 21')
    await button('거래처 저장').click()
    await page.locator('.supplier-info').filter({ hasText: '겨울상회' }).click()
    await button('거래처 삭제').click()
    await button('확인').click()
    await page.getByText('거래처 삭제를 완료했습니다.').waitFor()
    assert.deepEqual(writes.slice(2).map(row => row.method), ['PUT', 'POST', 'DELETE'])
    assert.equal(writes[3].body.contact, '영업부 내선 21')
    await capture('suppliers-dark')

    await checkRecommendationLinks(page, origin, width, capture)
    await page.locator('select[name="itemId"]').selectOption('89')
    await page.locator('.condition-preview').getByText('40%').waitFor()
    await page.getByRole('img', { name: '실제 발주량 (G)' }).waitFor()
    const actual = page.getByRole('table', { name: '월별 실제 발주량 상세' })
    await actual.getByText('0 G', { exact: true }).waitFor()
    await actual.getByText('3,500 G', { exact: true }).waitFor()
    const date = page.locator('[name="expectedReceiptOn"]')
    const expectedReceiptOn = await date.inputValue()
    await button('라이트 모드').click()
    await capture('conditions-light')
    await button('발주 추천 받기').click()
    await page.locator('.recommendation-summary').getByText('2,500 g').waitFor()
    assert.ok(await page.locator('.recommendation-summary').evaluate(node => node.getBoundingClientRect().bottom <= innerHeight + 1))
    await capture('result-light')
    await button('다크 모드').click()
    await capture('result-dark')
    assert.match(await actual.textContent(), /집계 중/)
    assert.match(await page.locator('[aria-label="발주 추세의 권장 추가 발주량"]').textContent(), /2,500 G/)
    await page.locator('.recommendation-result summary').click()
    await page.getByText('최근 28일', { exact: false }).waitFor()
    await noOverflow()
    assert.equal(await page.locator('.recommendation-days dd').count(), 3)
    assert.equal(await page.locator('.recommendation-result details dd').first().textContent(), '28 일')
    assert.equal(writes.length, 6)
    assert.deepEqual(writes[5].body, { itemId: 89, expectedReceiptOn })
    await date.fill('')
    assert.equal(await page.locator('.recommendation-result').count(), 0)
    await button('라이트 모드').click()
  } finally { await dispose() }
}
