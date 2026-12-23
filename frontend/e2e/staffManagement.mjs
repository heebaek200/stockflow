import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { createRequire } from 'node:module'
import { randomUUID } from 'node:crypto'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

// 실제 API·전용 테스트 DB·Vite(e2e/vite.config.js)를 먼저 실행한다. #29 개별 폼 검증은 반복하지 않는다.
const require = createRequire(import.meta.url)
const modulePath = process.env.UI_TEST_PLAYWRIGHT_MODULE || 'playwright'
const { chromium } = require(modulePath)
const { expect } = require(modulePath + '/test')
const origin = process.env.UI_TEST_ORIGIN || 'https://localhost:5199'
assert.equal(new URL(origin).hostname, 'localhost')
const database = process.env.UI_TEST_DB_NAME || 'stockflow_issue31'
assert.match(database, /^stockflow_issue(?:29|30|31)(?:_[a-z0-9]+)?$/)
const container = process.env.UI_TEST_MYSQL_CONTAINER
assert.ok(container && process.env.UI_TEST_DB_PASSWORD, '전용 테스트 DB 연결 설정이 필요합니다.')
function sql(query) {
  return execFileSync('docker', ['exec', '--env', `MYSQL_PWD=${process.env.UI_TEST_DB_PASSWORD}`, container,
    'mysql', '-uroot', '--default-character-set=utf8mb4', '-Nse', query, database],
  { encoding: 'utf8', windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] }).trim()
}
assert.equal(sql('SELECT DATABASE()'), database)
const suffix = randomUUID(), email = `ui31-${suffix}@example.test`, password = 'valid-password-123'
const hash = '$2a$10$It18aH3ZBMezK9ZKX9ClsukLOGrEtDxIMUzOGWySCY7l4QaB5Bj8W'
const owner = Number(sql(`INSERT INTO owner(email,signup_method,password_hash,display_name,created_at,updated_at) VALUES ('${email}','EMAIL','${hash}','점원 관리 검증 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)); SELECT LAST_INSERT_ID();`))
sql(`INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (${owner},'첫 번째 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)),(${owner},'두 번째 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)); INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES (${owner},'KAKAOPAY','${email}','${suffix}',9900,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)); SET @payment=LAST_INSERT_ID(); INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES (${owner},@payment,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)-INTERVAL 1 HOUR,UTC_TIMESTAMP(6)+INTERVAL 1 DAY);`)
const storeId = sql(`SELECT MIN(id) FROM store WHERE owner_id=${owner}`)
const otherStoreId = sql(`SELECT MAX(id) FROM store WHERE owner_id=${owner}`)
const browser = await chromium.launch({ headless: true, ...(process.env.UI_TEST_CHROMIUM ? { executablePath: process.env.UI_TEST_CHROMIUM } : {}) })
const context = await browser.newContext({ ignoreHTTPSErrors: true, viewport: { width: 1440, height: 1000 } })
const tab = await context.newPage()
const pageErrors = []
tab.on('pageerror', error => pageErrors.push(error.message))
let passed = 0
async function scenario(name, check) {
  if (process.env.UI_TEST_SCENARIO && !name.includes(process.env.UI_TEST_SCENARIO)) return
  await check(); console.log(`통과: ${name}`); passed++
}
const row = () => tab.getByRole('article').filter({ has: tab.getByRole('heading', { name: '통합 검증 점원', exact: true }) })
const accountDialog = tab.getByRole('dialog', { name: '계정 관리', exact: true })
const closeDialog = accountDialog.getByRole('button', { name: '닫기', exact: true })
async function changed(action) {
  const response = tab.waitForResponse(response => /\/api\/staff\?/.test(response.url()) && response.request().method() === 'GET')
  await action(); await response
  await expect(tab.getByText('점원 목록을 불러오는 중입니다.', { exact: true })).toHaveCount(0)
}
try {
  await tab.goto(origin + '/login')
  await tab.getByLabel('이메일', { exact: true }).fill(email)
  await tab.getByLabel('비밀번호', { exact: true }).fill(password)
  await tab.getByRole('button', { name: '로그인', exact: true }).click()
  await expect(tab).toHaveURL(/\/stores/)
  await tab.getByRole('link', { name: '점원 관리', exact: true }).click()
  await expect(tab).toHaveURL(origin + '/staff')
  if (process.env.UI_TEST_REVIEW === 'true') {
    const login = await context.request.post(origin + '/api/auth/owners/login', { data: { email, password } })
    const { data } = await login.json()
    for (const name of ['첫 대상', '둘째 대상']) {
      const response = await context.request.post(origin + '/api/staff', { headers: { Authorization: `Bearer ${data.accessToken}` },
        data: { storeId: Number(storeId), loginId: `${name === '첫 대상' ? 'first' : 'second'}-${suffix}`, displayName: name, password, canViewDashboard: false, canCorrectReceipt: false } })
      assert.equal(response.ok(), true)
    }
    await changed(() => tab.getByRole('button', { name: '목록 다시 불러오기' }).click())
    await scenario('생성 성공 후 중복 실패에 이전 성공 메시지가 남지 않음', async () => {
      await tab.getByLabel('소속 점포').selectOption(storeId)
      await tab.getByLabel('로그인 ID', { exact: true }).fill(`created-${suffix}`)
      await tab.getByLabel('이름', { exact: true }).fill('생성 검증')
      await tab.getByLabel('비밀번호', { exact: true }).fill(password)
      await changed(() => tab.getByRole('button', { name: '계정 만들기', exact: true }).click())
      await expect(tab.getByText('점원 계정을 생성했습니다.', { exact: true })).toHaveCount(1)
      await expect(tab.getByLabel('소속 점포')).toHaveValue('')
      await expect(tab.getByLabel('로그인 ID', { exact: true })).toHaveValue('')
      await expect(tab.getByLabel('이름', { exact: true })).toHaveValue('')
      await tab.getByLabel('소속 점포').selectOption(storeId)
      await tab.getByLabel('로그인 ID', { exact: true }).fill(`created-${suffix}`)
      await tab.getByLabel('이름', { exact: true }).fill('두 번째 점원')
      await tab.getByLabel('비밀번호', { exact: true }).fill(password)
      await tab.getByRole('button', { name: '계정 만들기', exact: true }).click()
      await expect(tab.getByRole('alert')).toContainText('이미 사용 중인 점원 로그인 ID')
      await expect(tab.getByText('점원 계정을 생성했습니다.', { exact: true })).toHaveCount(0)
    })
    await scenario('저장 성공 후 목록 조회 실패와 수동 복구', async () => {
      await tab.route('**/api/staff?**', route => route.abort())
      const target = tab.getByRole('article').filter({ has: tab.getByRole('heading', { name: '첫 대상', exact: true }) })
      await target.getByLabel('대시보드 조회').check()
      await target.getByRole('button', { name: '권한 저장' }).click()
      await expect(tab.getByText('변경은 저장되었지만 목록을 새로 불러오지 못했습니다. 목록을 다시 확인해 주세요.', { exact: true })).toBeVisible()
      await tab.unroute('**/api/staff?**')
      await changed(() => tab.getByRole('button', { name: '목록 다시 불러오기' }).click())
      await expect(tab.getByText('변경은 저장되었지만 목록을 새로 불러오지 못했습니다. 목록을 다시 확인해 주세요.', { exact: true })).toHaveCount(0)
      await expect(target.getByLabel('대시보드 조회')).toBeChecked()
    })
    await scenario('계정 요청 실패 및 성공 전에는 필터·대상 변경 차단', async () => {
      for (const kind of ['password', 'delete']) {
        await tab.getByRole('button', { name: '계정 관리: 첫 대상' }).click()
        if (kind === 'password') await tab.getByLabel('새 비밀번호', { exact: true }).fill(password)
        else await tab.getByRole('button', { name: '계정 삭제', exact: true }).click()
        let release
        const gate = new Promise(resolve => { release = resolve })
        const pattern = kind === 'password' ? '**/api/staff/*/password' : '**/api/staff/*'
        await tab.route(pattern, async route => { await gate; await route.fulfill({ status: 403, contentType: 'application/json', body: JSON.stringify({ code: 'ACCESS_DENIED', message: '접근 권한이 없습니다.' }) }) })
        await tab.getByRole('button', { name: kind === 'password' ? '비밀번호 재설정' : '삭제', exact: true }).click()
        await expect(closeDialog).toBeDisabled()
        await tab.keyboard.press('Escape')
        await expect(accountDialog).toBeVisible()
        await expect(tab.locator('#staff-filter')).toBeDisabled()
        await expect(tab.locator('[aria-label="계정 관리: 둘째 대상"]')).toBeDisabled()
        await expect(tab.locator('[aria-label="목록 다시 불러오기"]')).toBeDisabled()
        release()
        await expect(accountDialog.getByRole('alert').filter({ hasText: '접근 권한이 없습니다.' })).toBeVisible()
        await closeDialog.click()
        await expect(tab.getByLabel('소유 점포 필터')).toBeEnabled()
        await expect(tab.getByRole('button', { name: '계정 관리: 둘째 대상' })).toBeEnabled()
        await tab.unroute(pattern)
      }
      await tab.getByRole('button', { name: '계정 관리: 첫 대상' }).click()
      await tab.getByLabel('새 비밀번호', { exact: true }).fill(password)
      let releasePasswordRefresh
      const passwordRefreshGate = new Promise(resolve => { releasePasswordRefresh = resolve })
      let passwordRefreshStarted
      const passwordRefreshSeen = new Promise(resolve => { passwordRefreshStarted = resolve })
      await tab.route('**/api/staff?**', async route => {
        passwordRefreshStarted()
        await passwordRefreshGate
        await route.continue()
      })
      await tab.getByRole('button', { name: '비밀번호 재설정', exact: true }).click()
      await passwordRefreshSeen
      await expect(accountDialog).toBeVisible()
      await expect(accountDialog.getByText('비밀번호를 재설정했습니다.')).toBeVisible()
      await expect(tab.locator('[aria-label="목록 다시 불러오기"]')).toBeDisabled()
      releasePasswordRefresh()
      await expect(accountDialog).toBeVisible()
      await expect(accountDialog.getByText('비밀번호를 재설정했습니다.')).toBeVisible()
      await tab.unroute('**/api/staff?**')
      await closeDialog.click()
      await expect(tab.getByLabel('소유 점포 필터')).toBeEnabled()
      await expect(tab.getByRole('button', { name: '계정 관리: 둘째 대상' })).toBeEnabled()
      await tab.getByRole('button', { name: '계정 관리: 첫 대상' }).click()
      await tab.getByRole('button', { name: '계정 삭제', exact: true }).click()
      await changed(() => tab.getByRole('button', { name: '삭제', exact: true }).click())
      await expect(accountDialog).toHaveCount(0)
      await expect(tab.getByLabel('소유 점포 필터')).toBeEnabled()
      await expect(tab.getByRole('button', { name: '계정 관리: 둘째 대상' })).toBeEnabled()
    })
  } else if (process.env.UI_TEST_ONLY_STATES === 'true') {
    await expect(tab.getByText('선택한 조건에 해당하는 점원이 없습니다.', { exact: true })).toBeVisible()
    const login = await context.request.post(origin + '/api/auth/owners/login', { data: { email, password } })
    const { data } = await login.json()
    const created = await context.request.post(origin + '/api/staff', { headers: { Authorization: `Bearer ${data.accessToken}` },
      data: { storeId: Number(storeId), loginId: `deny31-${suffix}`, displayName: '접근 제한 검증', password, canViewDashboard: false, canCorrectReceipt: false } })
    assert.equal(created.ok(), true)
    await scenario('목록 로딩·조회 실패·수동 재시도', async () => {
      let release
      const gate = new Promise(resolve => { release = resolve })
      await tab.route('**/api/staff?**', async route => { await gate; await route.continue() })
      await tab.getByRole('button', { name: '목록 다시 불러오기' }).click()
      await expect(tab.getByText('점원 목록을 불러오는 중입니다.', { exact: true })).toBeVisible()
      release()
      await expect(tab.getByText('점원 목록을 불러오는 중입니다.', { exact: true })).toHaveCount(0)
      await tab.unroute('**/api/staff?**')
      await tab.route('**/api/staff?**', route => route.abort())
      await tab.getByRole('button', { name: '목록 다시 불러오기' }).click()
      await expect(tab.getByRole('alert')).toContainText('서버에 연결할 수 없습니다.')
      await expect(tab.getByText('선택한 조건에 해당하는 점원이 없습니다.', { exact: true })).toHaveCount(0)
      await tab.unroute('**/api/staff?**')
      await changed(() => tab.getByRole('button', { name: '목록 다시 불러오기' }).click())
      await expect(tab.getByRole('alert')).toHaveCount(0)
    })
    await scenario('소유 점포 조회 오류·폼 차단·재시도', async () => {
      await tab.route('**/api/stores?**', route => route.abort())
      await tab.reload()
      await expect(tab.getByRole('button', { name: '점포 목록 다시 불러오기' })).toBeVisible()
      await expect(tab.getByRole('button', { name: '계정 만들기', exact: true })).toHaveCount(0)
      await tab.unroute('**/api/stores?**')
      await tab.getByRole('button', { name: '점포 목록 다시 불러오기' }).click()
      await expect(tab.getByLabel('소속 점포')).toBeVisible()
    })
    await scenario('실제 점원 로그인·점주 메뉴 숨김·직접 경로 접근 제한', async () => {
      const staffContext = await browser.newContext({ ignoreHTTPSErrors: true })
      const staffPage = await staffContext.newPage()
      await staffPage.goto(origin + '/login')
      await staffPage.getByRole('button', { name: '점원', exact: true }).click()
      await staffPage.getByLabel('로그인 ID', { exact: true }).fill(`deny31-${suffix}`)
      await staffPage.getByLabel('비밀번호', { exact: true }).fill(password)
      await staffPage.getByRole('button', { name: '로그인', exact: true }).click()
      await expect(staffPage).toHaveURL(origin + '/stores/' + storeId + '/work')
      await expect(staffPage.getByRole('heading', { name: '점원 업무', exact: true })).toBeVisible()
      await expect(staffPage.getByRole('link', { name: '점원 관리', exact: true })).toHaveCount(0)
      await staffPage.goto(origin + '/staff')
      await expect(staffPage).toHaveURL(origin + '/account')
      await expect(staffPage.getByRole('heading', { name: '점원 계정 만들기', exact: true })).toHaveCount(0)
      await staffContext.close()
    })
    await scenario('계정 요청 중 필터 변경 제한 및 완료 후 해제', async () => {
      await changed(() => tab.getByRole('button', { name: '목록 다시 불러오기' }).click())
      await changed(() => tab.getByLabel('소유 점포 필터').selectOption(storeId))
      await tab.getByRole('button', { name: '계정 관리: 접근 제한 검증' }).click()
      await tab.getByLabel('새 비밀번호', { exact: true }).fill(password)
      let release
      const gate = new Promise(resolve => { release = resolve })
      await tab.route('**/api/staff/*/password', async route => { await gate; await route.continue() })
      await tab.getByRole('button', { name: '비밀번호 재설정', exact: true }).click()
      await expect(tab.locator('#staff-filter')).toBeDisabled()
      await expect(closeDialog).toBeDisabled()
      const refreshed = tab.waitForResponse(response => /\/api\/staff\?/.test(response.url()))
      release()
      const response = await refreshed
      assert.equal(new URL(response.url()).searchParams.get('storeId'), storeId)
      await closeDialog.click()
      await expect(tab.getByLabel('소유 점포 필터')).toBeEnabled()
      await changed(() => tab.getByLabel('소유 점포 필터').selectOption(otherStoreId))
      await expect(tab.getByRole('article')).toHaveCount(0)
      await tab.unroute('**/api/staff/*/password')
    })
    await scenario('소유 점포 없는 실제 계정의 생성 안내', async () => {
      const emptyEmail = `empty31-${suffix}@example.test`
      sql(`INSERT INTO owner(email,signup_method,password_hash,display_name,created_at,updated_at) VALUES ('${emptyEmail}','EMAIL','${hash}','점포 없는 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6));`)
      const emptyContext = await browser.newContext({ ignoreHTTPSErrors: true })
      const emptyPage = await emptyContext.newPage()
      await emptyPage.goto(origin + '/login')
      await emptyPage.getByLabel('이메일', { exact: true }).fill(emptyEmail)
      await emptyPage.getByLabel('비밀번호', { exact: true }).fill(password)
      await emptyPage.getByRole('button', { name: '로그인', exact: true }).click()
      await expect(emptyPage).toHaveURL(origin + '/stores')
      await emptyPage.getByRole('link', { name: '점원 관리', exact: true }).click()
      await expect(emptyPage.getByText('점포를 먼저 등록한 뒤 점원 계정을 생성해 주세요.', { exact: true })).toBeVisible()
      await expect(emptyPage.getByRole('button', { name: '계정 만들기', exact: true })).toHaveCount(0)
      await emptyContext.close()
    })
  } else {
  await scenario('점주 메뉴·실제 소유 점포·초기 빈 목록', async () => {
    await expect(tab.getByText('선택한 조건에 해당하는 점원이 없습니다.', { exact: true })).toBeVisible()
    await expect(tab.getByLabel('소속 점포').locator('option')).toHaveCount(3)
  })
  await scenario('실제 생성 폼 조립·생성 후 서버 목록·초기 독립 권한', async () => {
    await tab.getByLabel('소속 점포').selectOption(storeId)
    await tab.getByLabel('로그인 ID', { exact: true }).fill(`ui31-${suffix}`)
    await tab.getByLabel('이름', { exact: true }).fill('통합 검증 점원')
    await tab.getByLabel('비밀번호', { exact: true }).fill(password)
    await tab.getByRole('group', { name: '초기 권한' }).getByLabel('대시보드 조회').check()
    await changed(() => tab.getByRole('button', { name: '계정 만들기', exact: true }).click())
    await expect(row().getByLabel('대시보드 조회')).toBeChecked()
    await expect(row().getByLabel('실입고 정정')).not.toBeChecked()
  })
  const staffId = sql(`SELECT id FROM staff WHERE login_id='ui31-${suffix}'`)
  await scenario('소유 점포 필터·빈 상태·재조회', async () => {
    await changed(() => tab.getByLabel('소유 점포 필터').selectOption(otherStoreId))
    await expect(row()).toHaveCount(0)
    await expect(tab.getByText('선택한 조건에 해당하는 점원이 없습니다.', { exact: true })).toBeVisible()
    await changed(() => tab.getByLabel('소유 점포 필터').selectOption(storeId))
    await expect(row()).toBeVisible()
  })
  await scenario('한 권한만 변경·서버 재조회 후 다른 권한 보존', async () => {
    await row().getByLabel('실입고 정정').check()
    await changed(() => row().getByRole('button', { name: '권한 저장', exact: true }).click())
    await expect(row().getByLabel('대시보드 조회')).toBeChecked()
    await expect(row().getByLabel('실입고 정정')).toBeChecked()
    assert.equal(sql(`SELECT CONCAT(can_view_dashboard+0,':',can_correct_receipt+0) FROM staff_assignment WHERE staff_id=${staffId}`), '1:1')
  })
  await scenario('배정 회수·권한 false·편집 차단·원래 점포 복원', async () => {
    await row().getByRole('button', { name: '배정 회수', exact: true }).click()
    await changed(() => row().getByRole('button', { name: '회수 확인' }).click())
    await expect(row().getByText('배정 회수됨')).toBeVisible()
    await expect(row().getByLabel('대시보드 조회')).not.toBeChecked()
    await expect(row().getByLabel('실입고 정정')).toBeDisabled()
    await row().getByRole('button', { name: '원래 점포로 복원' }).click()
    await row().getByLabel('실입고 정정').check()
    await changed(() => row().getByRole('button', { name: '복원 확인' }).click())
    await expect(row().getByLabel('대시보드 조회')).not.toBeChecked()
    await expect(row().getByLabel('실입고 정정')).toBeChecked()
    assert.equal(sql(`SELECT CONCAT(store_id,':',can_view_dashboard+0,':',can_correct_receipt+0) FROM staff_assignment WHERE staff_id=${staffId}`), `${storeId}:0:1`)
  })
  await scenario('실제 409 충돌·거절 뒤 서버 상태 일치', async () => {
    sql(`UPDATE staff_assignment SET deleted_at=UTC_TIMESTAMP(6),can_view_dashboard=false,can_correct_receipt=false WHERE staff_id=${staffId}`)
    await row().getByLabel('대시보드 조회').check()
    await changed(() => row().getByRole('button', { name: '권한 저장', exact: true }).click())
    await expect(tab.getByRole('alert')).toContainText('충돌')
    await expect(row().getByText('배정 회수됨')).toBeVisible()
    await row().getByRole('button', { name: '원래 점포로 복원' }).click()
    await changed(() => row().getByRole('button', { name: '복원 확인' }).click())
  })
  await scenario('실제 이용권 만료 거절·성공으로 표시하지 않음', async () => {
    sql(`UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE owner_id=${owner}`)
    await row().getByLabel('대시보드 조회').check()
    await changed(() => row().getByRole('button', { name: '권한 저장', exact: true }).click())
    await expect(tab.getByRole('alert')).toContainText('이용권')
    await expect(row().getByLabel('대시보드 조회')).not.toBeChecked()
    sql(`UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)+INTERVAL 1 DAY WHERE owner_id=${owner}`)
  })
  await scenario('연결 실패·권한 거절은 실패 안내 후 서버 상태 확인', async () => {
    for (const status of [0, 403]) {
      await tab.route('**/api/staff/*/permissions', route => status === 0 ? route.abort() : route.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ code: 'ACCESS_DENIED', message: '접근 권한이 없습니다.' }) }))
      await row().getByLabel('대시보드 조회').check()
      await changed(() => row().getByRole('button', { name: '권한 저장', exact: true }).click())
      await expect(tab.getByRole('alert')).toContainText(status ? '권한' : '연결')
      await expect(row().getByLabel('대시보드 조회')).not.toBeChecked()
      await tab.unroute('**/api/staff/*/permissions')
    }
  })
  await scenario('저장 성공·목록 실패 구분 및 재시도 복구', async () => {
    await tab.route('**/api/staff?**', route => route.abort())
    await row().getByLabel('대시보드 조회').check()
    await row().getByRole('button', { name: '권한 저장', exact: true }).click()
    await expect(tab.getByText('변경은 저장되었지만 목록을 새로 불러오지 못했습니다. 목록을 다시 확인해 주세요.', { exact: true })).toBeVisible()
    await tab.unroute('**/api/staff?**')
    await changed(() => tab.getByRole('button', { name: '목록 다시 불러오기' }).click())
    await expect(row().getByLabel('대시보드 조회')).toBeChecked()
  })
  await scenario('기존 계정 작업 폼 조립·재설정 콜백 목록 갱신', async () => {
    await row().getByRole('button', { name: '계정 관리: 통합 검증 점원' }).click()
    await tab.getByLabel('새 비밀번호', { exact: true }).fill(password)
    await changed(() => tab.getByRole('button', { name: '비밀번호 재설정', exact: true }).click())
    await expect(tab.getByText('비밀번호를 재설정했습니다.', { exact: true }).first()).toBeVisible()
  })
  await scenario('데스크톱·모바일 주요 화면과 폼·가로 넘침', async () => {
    for (const [label, width, height] of [['desktop', 1440, 1000], ['mobile', 390, 844]]) {
      await tab.setViewportSize({ width, height })
      await expect(accountDialog).toBeVisible()
      await expect(tab.getByLabel('새 비밀번호', { exact: true })).toBeVisible()
      assert.equal(await tab.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true)
      await tab.screenshot({ path: join(tmpdir(), `stockflow-31-${label}.png`), fullPage: true })
    }
  })
  await scenario('기존 계정 삭제 콜백·삭제된 점원 목록 제외', async () => {
    await tab.getByRole('button', { name: '계정 삭제', exact: true }).click()
    await changed(() => tab.getByRole('button', { name: '삭제', exact: true }).click())
    await expect(row()).toHaveCount(0)
    await expect(tab.getByText('점원 계정을 삭제했습니다.', { exact: true })).toBeVisible()
  })
  }
  assert.deepEqual(pageErrors, [])
  console.log(`총 ${passed}개 시나리오 통과`)
} finally { await browser.close() }
