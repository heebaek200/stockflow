import assert from 'node:assert/strict'

/** 실제로 보이는 점포 메뉴를 열어 데스크톱과 모바일에서 동일한 동선을 확인한다. */
export async function openStoreMenu(page) {
  const mobile = page.viewportSize().width < 1024
  if (mobile) await page.getByRole('button', { name: '점포 메뉴 열기' }).click()
  return page.getByRole('navigation', { name: mobile ? '모바일 점포 메뉴' : '점포 메뉴', exact: true })
}

/** 현재 업무에 해당하는 링크 하나만 선택됐는지 확인한 뒤 본문으로 돌아간다. */
export async function checkCurrentMenu(page, href) {
  const menu = await openStoreMenu(page)
  assert.equal(await menu.locator('a[aria-current=page]').getAttribute('href'), href)
  if (page.viewportSize().width < 1024) await page.getByRole('button', { name: '메뉴 닫기' }).click()
}

/** 점포 확인 중 메뉴가 바뀌지 않고 계정 단위 화면에도 진입 점포가 유지되는지 확인한다. */
export async function checkStoreMenuContext(page, origin) {
  const dashboard = '/stores/21/dashboard'
  const items = '/stores/21/items'
  const storeDetail = origin + '/api/stores/21'
  const mainMenu = () => page.getByRole('navigation', { name: '전체 메뉴', exact: true })
  const mainMenuButton = page.getByRole('button', { name: '전체 메뉴 열기' })
  const heading = name => page.getByRole('heading', { name, exact: true, level: 1 })
  const waitForMainMenu = async () => {
    await (page.viewportSize().width < 1024 ? mainMenuButton : mainMenu()).waitFor()
  }
  const load = async path => {
    const response = Promise.withResolvers()
    const delayStore = route => response.promise.then(() => route.fallback())
    await page.route(storeDetail, delayStore)
    try {
      await Promise.all([page.waitForRequest(storeDetail), page.goto(origin + path)])
      assert.equal(await page.locator('nav[aria-label="전체 메뉴"], button[aria-label="전체 메뉴 열기"]').count(), 0)
      response.resolve()
      await checkCurrentMenu(page, path)
    } finally {
      response.resolve()
      await page.unroute(storeDetail, delayStore)
    }
  }

  await load(dashboard)
  await load(items)
  await page.goBack()
  await checkCurrentMenu(page, dashboard)
  await page.goForward()
  await checkCurrentMenu(page, items)

  for (const [base, label, title] of [['/suppliers', '거래처', '거래처'], ['/staff', '점원 관리', '점원 관리']]) {
    await page.goto(origin + dashboard)
    const menu = await openStoreMenu(page)
    const path = base + '?storeId=21'
    await menu.getByRole('link', { name: label, exact: true }).click()
    await heading(title).waitFor()
    await checkCurrentMenu(page, path)
    await page.reload()
    await checkCurrentMenu(page, path)
    await page.goBack()
    await checkCurrentMenu(page, dashboard)
    await page.goForward()
    await checkCurrentMenu(page, path)
    await (await openStoreMenu(page)).getByRole('link', { name: '품목·재고' }).click()
    await checkCurrentMenu(page, items)

    await page.goto(origin + '/stores')
    await waitForMainMenu()
    const mobile = page.viewportSize().width < 1024
    if (mobile) await mainMenuButton.click()
    const entryMenu = mobile ? page.getByRole('navigation', { name: '모바일 전체 메뉴' }) : mainMenu()
    await entryMenu.getByRole('link', { name: base === '/suppliers' ? '거래처 관리' : label, exact: true }).click()
    await heading(title).waitFor()
    await waitForMainMenu()
    assert.equal(page.url(), origin + base)
  }

  await page.goto(origin + '/suppliers?storeId=21')
  await checkCurrentMenu(page, '/suppliers?storeId=21')
  await page.evaluate(() => {
    const key = 'stockflow.selected-store.12'
    localStorage.setItem(key, '22')
    window.dispatchEvent(new StorageEvent('storage', { key, newValue: '22' }))
  })
  try {
    await waitForMainMenu()
    await heading('거래처').waitFor()
    await page.reload()
    await waitForMainMenu()
    await heading('거래처').waitFor()
  } finally {
    await page.evaluate(() => localStorage.setItem('stockflow.selected-store.12', '21'))
  }
}
