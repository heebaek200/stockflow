import assert from 'node:assert/strict'
import { mockPurchase } from './purchase.mjs'

/** 첫 설정을 마친 점주의 두 번째 탭에서 다른 점포의 대시보드를 연다. */
async function switchStore(page, origin) {
  const other = await page.context().newPage()
  const stores = [{ id: 21, name: '모닝베이크 성수점' }, { id: 22, name: '모닝베이크 연남점' }]
  await other.route('https://cdn.jsdelivr.net/**', route => route.abort())
  await other.route(origin + '/api/stores**', route => {
    const reply = data => route.fulfill({ json: { code: 'SUCCESS', data } })
    switch (new URL(route.request().url()).pathname) {
      case '/api/stores': return reply({ items: stores, page: 0, size: 100, totalElements: stores.length })
      case '/api/stores/22': return reply(stores[1])
      case '/api/stores/22/items': return reply({ items: [], page: 0, size: 100, totalElements: 0 })
      case '/api/stores/22/dashboard': return reply({ months: [] })
      default: return route.fallback()
    }
  })
  try {
    await other.goto(origin + '/stores')
    await other.getByRole('button', { name: '모닝베이크 연남점 열기' }).click()
    await other.getByRole('heading', { name: '모닝베이크 연남점 점포 대시보드', exact: true }).waitFor()
    assert.equal(other.url(), origin + '/stores/22/dashboard')
    await page.getByRole('heading', { name: '점포 선택', exact: true }).waitFor()
    assert.equal(page.url(), origin + '/stores')
    assert.equal(await page.evaluate(() => localStorage.getItem('stockflow.selected-store.12')), '22')
    assert.equal(await page.locator('dialog[open], .entry-form, .recommendation-record, .recommendation-summary').count(), 0)
    assert.equal(await page.getByText('모닝베이크 성수점').count(), 0)
  } finally {
    await other.close()
  }
}

/** 저장 확인 중과 추천·이력 열람 중의 탭 전환, 저장소 이벤트보다 빠른 요청을 검증한다. */
export async function checkStoreSelection(page, origin) {
  const { dispose, writes } = await mockPurchase(page, origin)
  const button = name => page.getByRole('button', { name, exact: true })
  const base = origin + '/stores/21/'
  const selectFirst = () => page.evaluate(() => localStorage.setItem('stockflow.selected-store.12', '21'))
  const openRecommendation = async () => {
    await page.goto(base + 'recommendations')
    await page.locator('select[name="itemId"]').selectOption('89')
    await page.locator('.condition-preview').getByText('40%').waitFor()
    await page.getByRole('img', { name: '실제 발주량 (G)' }).waitFor()
  }
  const calls = []
  page.on('request', request => {
    const path = new URL(request.url()).pathname
    if (path.startsWith('/api/stores/21/')) calls.push(request.method() + ' ' + path)
  })
  await page.route(origin + '/api/stores/21/sales**', route => route.fulfill({
    json: { data: { items: [], totalElements: 0, page: 0, size: 20 } },
  }))
  try {
    await page.goto(base + 'sales')
    await page.locator('.entry-balance').getByText('42 개').first().waitFor()
    await page.locator('[name="quantity"]').fill('2')
    await button('판매 저장').click()
    await page.getByRole('dialog', { name: '판매 저장 확인' }).waitFor()
    await switchStore(page, origin)
    assert.ok(!calls.some(call => call.startsWith('POST ')))

    await selectFirst()
    await openRecommendation()
    await switchStore(page, origin)

    await selectFirst()
    await openRecommendation()
    await page.getByRole('main').getByRole('link', { name: '추천 이력' }).click()
    await button('상세 보기').click()
    await page.locator('.recommendation-summary').getByText('1,200 g').waitFor()
    await switchStore(page, origin)
    calls.length = 0
    for (const navigate of [() => page.goBack(), () => page.goForward(), () => page.reload()]) {
      await navigate()
      await page.getByRole('heading', { name: '점포 선택', exact: true }).waitFor()
      assert.equal(page.url(), origin + '/stores')
    }
    assert.deepEqual(calls, [])

    // 같은 이벤트 처리 중에 선택만 바꿔 storage 알림이 도착하기 전의 클릭을 재현한다.
    for (const history of [false, true]) {
      await selectFirst()
      if (history) await page.goto(base + 'recommendations/history')
      else await openRecommendation()
      const action = button(history ? '상세 보기' : '발주 추천 받기')
      await action.waitFor()
      calls.length = 0
      await action.evaluate(element => {
        localStorage.removeItem('stockflow.selected-store.12')
        element.click()
      })
      await page.getByRole('heading', { name: '점포 선택', exact: true }).waitFor()
      assert.equal(page.url(), origin + '/stores')
      assert.deepEqual(calls, [])
    }
    assert.deepEqual(writes, [])
  } finally {
    await dispose()
  }
}
