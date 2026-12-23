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

/** 관리 목록·폼을 유지한 채 점포 상세만 다시 확인할 수 있어야 한다. */
async function checkManagementStoreRetry(page, origin, waitForMainMenu) {
  const storeDetail = origin + '/api/stores/21'
  const storeList = url => url.pathname === '/api/stores'
  const listFixture = route => route.fulfill({ json: { code: 'SUCCESS', data: {
    items: [{ id: 21, name: '테스트 점포' }], page: 0, size: 100, totalElements: 1,
  } } })
  const notice = page.getByRole('alert').filter({ hasText: '점포 정보를 불러오지 못했습니다.' })
  const retry = page.getByRole('button', { name: '다시 확인', exact: true })
  const pending = page.getByText('점포 정보를 확인하는 중입니다.', { exact: true })
  const expectedErrors = []
  await page.route(storeList, listFixture)
  try {
    for (const suppliers of [true, false]) {
      const base = suppliers ? '/suppliers' : '/staff'
      const path = base + '?storeId=21'
      const listApi = '/api' + base
      let managementListRequests = 0
      const trackList = request => {
        if (new URL(request.url()).pathname === listApi) managementListRequests++
      }
      const recovery = Promise.withResolvers()
      let attempts = 0
      const failThenRecover = route => {
        if (++attempts > 1) return recovery.promise.then(() => route.fallback())
        if (!suppliers) return route.abort('failed')
        return route.fulfill({ status: 503, json: { code: 'SERVICE_UNAVAILABLE', message: '일시적인 오류' } })
      }
      page.on('request', trackList)
      await page.route(storeDetail, failThenRecover)
      try {
        await page.goto(origin + path)
        await notice.waitFor()
        await waitForMainMenu()
        await page.getByText(suppliers ? '등록된 활성 거래처가 없습니다.' : '선택한 조건에 해당하는 점원이 없습니다.', { exact: true }).waitFor()
        const input = page.getByRole('textbox', { name: suppliers ? '이름' : '로그인 ID', exact: true })
        if (suppliers) {
          expectedErrors.push({ status: 503, url: storeDetail })
          await page.getByRole('button', { name: '거래처 등록', exact: true }).click()
          await page.getByRole('dialog').getByRole('button', { name: '다시 확인', exact: true }).waitFor()
        } else {
          await Promise.all([
            page.waitForResponse(response => new URL(response.url()).pathname === listApi),
            page.getByLabel('소유 점포 필터').selectOption('21'),
          ])
        }
        await input.fill('retry-draft')
        const listRequestsBeforeRetry = managementListRequests
        await Promise.all([page.waitForRequest(storeDetail), retry.click()])
        await pending.waitFor()
        assert.equal(await input.inputValue(), 'retry-draft')
        const response = page.waitForResponse(storeDetail)
        recovery.resolve()
        assert.equal((await response).status(), 200)
        await pending.waitFor({ state: 'hidden' })
        assert.equal(await input.inputValue(), 'retry-draft')
        if (suppliers) await page.getByRole('dialog').getByRole('button', { name: '닫기', exact: true }).click()
        else assert.equal(await page.getByLabel('소유 점포 필터').inputValue(), '21')
        await checkCurrentMenu(page, path)
        assert.equal(page.url(), origin + path)
        assert.equal(attempts, 2)
        assert.equal(managementListRequests, listRequestsBeforeRetry)
      } finally {
        recovery.resolve()
        await page.unroute(storeDetail, failThenRecover)
        page.off('request', trackList)
      }

      const status = suppliers ? 404 : 403
      const code = suppliers ? 'RESOURCE_NOT_FOUND' : 'ACCESS_DENIED'
      const deny = route => route.fulfill({ status, json: { code, message: '점포에 접근할 수 없습니다.' } })
      await page.route(storeDetail, deny)
      try {
        const response = page.waitForResponse(storeDetail)
        await page.reload()
        assert.equal((await response).status(), status)
        expectedErrors.push({ status, url: storeDetail })
        await waitForMainMenu()
        await page.getByRole('heading', { name: suppliers ? '거래처' : '점원 관리', exact: true, level: 1 }).waitFor()
        assert.equal(await notice.count(), 0)
        assert.equal(await retry.count(), 0)
        assert.equal(await page.locator('nav[aria-label="점포 메뉴"], button[aria-label="점포 메뉴 열기"]').count(), 0)
      } finally {
        await page.unroute(storeDetail, deny)
      }
    }
  } finally {
    await page.unroute(storeList, listFixture)
  }
  return expectedErrors
}

/** 점포 확인 중 메뉴가 바뀌지 않고 계정 단위 화면에도 진입 점포가 유지되는지 확인한다. */
export async function checkStoreMenuContext(page, origin) {
  const dashboard = '/stores/21/dashboard'
  const items = '/stores/21/items'
  const storeDetail = origin + '/api/stores/21'
  const mainMenu = () => page.getByRole('navigation', { name: '전체 메뉴', exact: true })
  const mainMenuButton = page.getByRole('button', { name: '전체 메뉴 열기' })
  const heading = name => page.getByRole('heading', { name, exact: true, level: 1 })
  const accountMenu = page.getByRole('navigation', { name: '계정 메뉴', exact: true })
  const waitForMainMenu = async () => {
    await (page.viewportSize().width < 1024 ? mainMenuButton : mainMenu()).waitFor()
  }
  const load = async (path, whileChecking, navigate = () => page.goto(origin + path)) => {
    const response = Promise.withResolvers()
    const delayStore = route => response.promise.then(() => route.fallback())
    await page.route(storeDetail, delayStore)
    try {
      await Promise.all([page.waitForRequest(storeDetail), navigate()])
      await page.getByText('점포 정보를 확인하는 중입니다.', { exact: true }).waitFor()
      assert.equal(await page.locator('nav[aria-label="전체 메뉴"], button[aria-label="전체 메뉴 열기"]').count(), 0)
      await whileChecking?.()
      response.resolve()
      await page.getByText('점포 정보를 확인하는 중입니다.', { exact: true }).waitFor({ state: 'hidden' })
    } finally {
      response.resolve()
      await page.unroute(storeDetail, delayStore)
    }
  }

  await load(dashboard)
  await checkCurrentMenu(page, dashboard)
  await load(items)
  await checkCurrentMenu(page, items)
  await page.goBack()
  await checkCurrentMenu(page, dashboard)
  await page.goForward()
  await checkCurrentMenu(page, items)

  for (const [base, accountLabel, title] of [['/suppliers', '거래처 관리', '거래처'], ['/staff', '점원 관리', '점원 관리']]) {
    await page.goto(origin + dashboard)
    await checkCurrentMenu(page, dashboard)
    const accountLink = accountMenu.getByRole('link', { name: accountLabel, exact: true })
    const path = base + '?storeId=21'
    await load(dashboard, async () => {
      await page.locator('summary[aria-label="계정 메뉴"]').click()
      for (const name of ['거래처 관리', '점원 관리']) {
        const unavailable = accountMenu.getByRole('link', { name, exact: true })
        assert.ok(await unavailable.isDisabled(), name)
        assert.equal(await unavailable.getAttribute('href'), null)
        await unavailable.click({ force: true })
        assert.equal(page.url(), origin + dashboard)
      }
      assert.equal(await accountMenu.getByRole('link', { name: '내 계정', exact: true }).getAttribute('href'), '/account')
    }, () => page.reload())
    assert.equal(await accountLink.getAttribute('href'), path)
    await accountLink.click()
    await heading(title).waitFor()
    assert.equal(page.url(), origin + path)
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
    await entryMenu.getByRole('link', { name: accountLabel, exact: true }).click()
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
  return checkManagementStoreRetry(page, origin, waitForMainMenu)
}
