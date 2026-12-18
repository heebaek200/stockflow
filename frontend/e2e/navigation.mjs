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
