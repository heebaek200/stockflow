import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { createRequire } from 'node:module'
import { randomUUID } from 'node:crypto'

// 실제 백엔드·테스트 DB·Vite(e2e/vite.config.js)를 먼저 실행한 뒤 이 파일을 실행한다.
const require = createRequire(import.meta.url)
const { chromium } = require(process.env.UI_TEST_PLAYWRIGHT_MODULE || 'playwright')
const { expect } = require((process.env.UI_TEST_PLAYWRIGHT_MODULE || 'playwright') + '/test')
const origin = process.env.UI_TEST_ORIGIN || 'https://localhost:5199'
assert.equal(new URL(origin).hostname, 'localhost')
const database = process.env.UI_TEST_DB_NAME || 'stockflow_issue29'
assert.match(database, /^stockflow_issue29(?:_[a-z0-9]+)?$/)
const container = process.env.UI_TEST_MYSQL_CONTAINER
assert.ok(container && process.env.UI_TEST_DB_PASSWORD, '전용 테스트 DB 연결 설정이 필요합니다.')
function sql(query) {
  return execFileSync('docker', ['exec', '--env', `MYSQL_PWD=${process.env.UI_TEST_DB_PASSWORD}`, container,
    'mysql', '-uroot', '--default-character-set=utf8mb4', '-Nse', query, database],
  { encoding: 'utf8', windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] }).trim()
}
assert.equal(sql('SELECT DATABASE()'), database)
const suffix = randomUUID(), email = `ui29-${suffix}@example.test`, deniedEmail = `ui29-denied-${suffix}@example.test`
// 공개 테스트 자격: valid-password-123의 BCrypt 해시.
const password = 'valid-password-123', hash = '$2a$10$It18aH3ZBMezK9ZKX9ClsukLOGrEtDxIMUzOGWySCY7l4QaB5Bj8W'
function seedOwner(address, active) {
  const id = Number(sql(`INSERT INTO owner(email,signup_method,password_hash,display_name,created_at,updated_at) VALUES ('${address}','EMAIL','${hash}','화면 검증 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)); SELECT LAST_INSERT_ID();`))
  sql(`INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (${id},'첫 번째 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)),(${id},'두 번째 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6));`)
  if (active) sql(`INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES (${id},'KAKAOPAY','${address}','${randomUUID()}',9900,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)); SET @payment=LAST_INSERT_ID(); INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES (${id},@payment,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)-INTERVAL 1 HOUR,UTC_TIMESTAMP(6)+INTERVAL 1 DAY);`)
  return id
}
const owner = seedOwner(email, true)
seedOwner(deniedEmail, false)
const store = Number(sql(`SELECT MAX(id) FROM store WHERE owner_id=${owner}`))
// 이 시나리오에서 생성하는 점원은 모두 대시보드 조회 권한을 부여받는다.
const staffLanding = origin + '/stores/' + store + '/dashboard'
const loginId = `staff-${suffix}`
const browser = await chromium.launch({ headless: true, ...(process.env.UI_TEST_CHROMIUM ? { executablePath: process.env.UI_TEST_CHROMIUM } : {}) })
let passed = 0
const regressionFailures = []
const contexts = []
async function page() {
  const context = await browser.newContext({ ignoreHTTPSErrors: true })
  contexts.push(context)
  const tab = await context.newPage()
  tab.on('pageerror', error => { throw error })
  return tab
}
async function login(tab, role, identity, secret) {
  await tab.goto(origin + '/login')
  await tab.getByRole('button', { name: role === 'staff' ? '점원' : '점주', exact: true }).click()
  await tab.getByLabel(role === 'staff' ? '로그인 ID' : '이메일', { exact: true }).fill(identity)
  await tab.getByLabel('비밀번호', { exact: true }).fill(secret)
  await tab.getByRole('button', { name: '로그인', exact: true }).click()
}
async function scenario(name, check) { await check(); console.log(`통과: ${name}`); passed++ }
async function ownerLanding(tab) {
  await expect(tab).toHaveURL(/\/stores(?:\/[1-9]\d*\/(?:onboarding|dashboard))?$/)
}
async function regressionScenario(name, check) {
  try { await scenario(name, check) }
  catch (error) { regressionFailures.push(name); console.error(`실패: ${name}\n${error.message}`) }
}
try {
  const manager = await page()
  await login(manager, 'owner', email, password)
  await ownerLanding(manager)
  await manager.goto(origin + '/e2e/fixtures/staff-account.html')
  const create = manager.getByRole('heading', { name: '점원 계정 만들기' })
  await expect(create).toBeVisible()
  await scenario('소유 점포 선택·초기 독립 권한·생성 성공 후 목록 갱신', async () => {
    await manager.getByLabel('소속 점포').selectOption('' + store)
    await manager.getByLabel('로그인 ID', { exact: true }).fill(loginId)
    await manager.getByLabel('이름', { exact: true }).fill('검증 점원')
    await manager.getByLabel('비밀번호', { exact: true }).fill(password)
    await manager.getByLabel('대시보드 조회', { exact: true }).check()
    await manager.getByRole('button', { name: '계정 만들기', exact: true }).click()
    await expect(manager.getByText('점원 계정을 생성했습니다.', { exact: true })).toBeVisible()
    await expect(manager.getByLabel('소속 점포')).toHaveValue('')
    await expect(manager.getByLabel('로그인 ID', { exact: true })).toHaveValue('')
    await expect(manager.getByLabel('이름', { exact: true })).toHaveValue('')
    await expect(manager.getByLabel('점원 수')).toHaveText('1')
    await expect(manager.getByLabel('목록 갱신 횟수')).toHaveText('2')
    assert.equal(sql(`SELECT CONCAT(a.store_id,':',a.can_view_dashboard+0,':',a.can_correct_receipt+0) FROM staff_assignment a JOIN staff s ON s.id=a.staff_id WHERE s.login_id='${loginId}'`), `${store}:1:0`)
  })
  await scenario('중복 ID 오류와 폼 입력 유지', async () => {
    await manager.getByLabel('소속 점포').selectOption(String(store))
    await manager.getByLabel('로그인 ID', { exact: true }).fill(loginId)
    await manager.getByLabel('이름', { exact: true }).fill('두 번째 점원')
    await manager.getByLabel('비밀번호', { exact: true }).fill(password)
    await manager.getByRole('button', { name: '계정 만들기', exact: true }).click()
    await expect(manager.getByLabel('로그인 ID', { exact: true })).toHaveAttribute('aria-invalid', 'true')
    await expect(manager.getByLabel('로그인 ID', { exact: true })).toHaveValue(loginId)
    await expect(manager.getByLabel('소속 점포')).toHaveValue(String(store))
    await expect(manager.getByLabel('이름', { exact: true })).toHaveValue('두 번째 점원')
    await expect(manager.getByLabel('비밀번호', { exact: true })).toHaveValue(password)
    await expect(manager.getByLabel('목록 갱신 횟수')).toHaveText('2')
    await expect(manager.getByText('점원 계정을 생성했습니다.', { exact: true })).toHaveCount(0)
  })
  await scenario('네트워크 요청 실패 시 성공 표시 없이 입력 유지', async () => {
    await manager.route('**/api/staff', route => route.request().method() === 'POST' ? route.abort() : route.continue())
    await manager.getByRole('button', { name: '계정 만들기', exact: true }).click()
    await expect(manager.getByRole('alert')).toContainText('서버에 연결할 수 없습니다.')
    await expect(manager.getByLabel('비밀번호', { exact: true })).toHaveValue(password)
    await manager.unroute('**/api/staff')
  })
  await scenario('비밀번호 재설정·삭제 권한 거절은 성공이나 목록 갱신 없이 입력 유지', async () => {
    sql(`UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE owner_id=${owner}`)
    try {
      await manager.getByLabel('새 비밀번호', { exact: true }).fill('not-applied-password')
      await manager.getByRole('button', { name: '비밀번호 재설정', exact: true }).click()
      await expect(manager.getByLabel('새 비밀번호', { exact: true })).toHaveValue('not-applied-password')
      await expect(manager.getByText('비밀번호를 재설정했습니다.', { exact: true })).toHaveCount(0)
      await manager.getByRole('button', { name: '계정 삭제', exact: true }).click()
      await manager.getByRole('button', { name: '삭제', exact: true }).click()
      await expect(manager.getByText('점원 계정을 삭제했습니다.', { exact: true })).toHaveCount(0)
      await expect(manager.getByRole('alert').filter({ hasText: '이용권을 확인해 주세요.' })).toHaveCount(2)
      await expect(manager.getByLabel('목록 갱신 횟수')).toHaveText('2')
      await manager.getByRole('button', { name: '취소', exact: true }).click()
    } finally { sql(`UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)+INTERVAL 1 DAY WHERE owner_id=${owner}`) }
  })
  const staff = await page()
  await scenario('실제 생성한 점원 ID 로그인 및 비밀번호 변경 링크', async () => {
    await login(staff, 'staff', loginId, password)
    await expect(staff).toHaveURL(staffLanding)
    await staff.locator('summary[aria-label="계정 메뉴"]').click()
    await staff.getByRole('link', { name: '내 계정', exact: true }).click()
    await expect(staff).toHaveURL(origin + '/account')
    await staff.getByRole('link', { name: '비밀번호 변경', exact: true }).click()
    await expect(staff).toHaveURL(origin + '/account/password')
  })
  await scenario('잘못된 현재 비밀번호와 새 비밀번호 길이 오류 시 입력 유지', async () => {
    await staff.getByLabel('현재 비밀번호', { exact: true }).fill('wrong-password')
    await staff.getByLabel('새 비밀번호', { exact: true }).fill('changed-password-123')
    await staff.getByRole('button', { name: '비밀번호 변경', exact: true }).click()
    await expect(staff.getByLabel('현재 비밀번호', { exact: true })).toHaveAttribute('aria-invalid', 'true')
    await expect(staff.getByLabel('새 비밀번호', { exact: true })).toHaveValue('changed-password-123')
    await staff.getByLabel('새 비밀번호', { exact: true }).fill('가'.repeat(25))
    await staff.getByRole('button', { name: '비밀번호 변경', exact: true }).click()
    await expect(staff.getByLabel('새 비밀번호', { exact: true })).toHaveAttribute('aria-invalid', 'true')
  })
  await scenario('비밀번호 변경 성공 후 로그인 이동·새 비밀번호 인증', async () => {
    await staff.getByLabel('현재 비밀번호', { exact: true }).fill(password)
    await staff.getByLabel('새 비밀번호', { exact: true }).fill('changed-password-123')
    await staff.getByRole('button', { name: '비밀번호 변경', exact: true }).click()
    await expect(staff).toHaveURL(origin + '/login')
    await expect(staff.getByRole('heading', { name: '로그인', exact: true })).toBeVisible()
    await expect(staff.getByRole('button', { name: '점원', exact: true })).toBeVisible()
    await login(staff, 'staff', loginId, 'changed-password-123')
    await expect(staff).toHaveURL(staffLanding)
  })
  await scenario('점주 재설정 성공 후 목록 갱신·새 자격 로그인', async () => {
    await manager.getByLabel('새 비밀번호', { exact: true }).fill('reset-password-123')
    await manager.getByRole('button', { name: '비밀번호 재설정', exact: true }).click()
    await expect(manager.getByText('비밀번호를 재설정했습니다.', { exact: true })).toBeVisible()
    await expect(manager.getByLabel('목록 갱신 횟수')).toHaveText('3')
    const resetStaff = await page()
    await login(resetStaff, 'staff', loginId, 'reset-password-123')
    await expect(resetStaff).toHaveURL(staffLanding)
  })
  await scenario('계정 삭제 확인·성공 후 목록 갱신·삭제 ID 로그인 거절', async () => {
    await manager.getByRole('button', { name: '계정 삭제', exact: true }).click()
    await manager.getByRole('button', { name: '삭제', exact: true }).click()
    await expect(manager.getByLabel('점원 수')).toHaveText('0')
    await expect(manager.getByLabel('목록 갱신 횟수')).toHaveText('4')
    const deleted = await page()
    await login(deleted, 'staff', loginId, 'reset-password-123')
    await expect(deleted.getByRole('alert').first()).toContainText('로그인 정보를 확인해 주세요.')
    await expect(deleted).toHaveURL(origin + '/login')
    await expect(deleted.getByLabel('로그인 ID', { exact: true })).toHaveValue(loginId)
    await expect(deleted.getByLabel('비밀번호', { exact: true })).toHaveValue('reset-password-123')
  })
  await scenario('이용권 없는 점주의 실제 권한 거절과 입력 유지', async () => {
    const denied = await page()
    await login(denied, 'owner', deniedEmail, password)
    await ownerLanding(denied)
    await denied.goto(origin + '/e2e/fixtures/staff-account.html')
    await denied.getByLabel('소속 점포').selectOption({ label: '첫 번째 점포' })
    await denied.getByLabel('로그인 ID', { exact: true }).fill('denied-' + suffix)
    await denied.getByLabel('이름', { exact: true }).fill('거절 검증')
    await denied.getByLabel('비밀번호', { exact: true }).fill(password)
    await denied.getByRole('button', { name: '계정 만들기', exact: true }).click()
    await expect(denied.getByRole('alert')).toContainText('이용권을 확인해 주세요.')
    await expect(denied.getByLabel('비밀번호', { exact: true })).toHaveValue(password)
    await expect(denied.getByLabel('점원 수')).toHaveText('0')
    await expect(denied.getByLabel('목록 갱신 횟수')).toHaveText('1')
  })
  await scenario('빈 점포 상태·점주 비밀번호 화면 역할 거절·모바일 폼', async () => {
    const deniedPage = await page()
    await login(deniedPage, 'owner', deniedEmail, password)
    await ownerLanding(deniedPage)
    await deniedPage.goto(origin + '/account/password')
    await expect(deniedPage.getByRole('alert')).toContainText('점원 본인만 비밀번호를 변경할 수 있습니다.')
    await manager.setViewportSize({ width: 390, height: 844 })
    await expect(manager.getByLabel('소속 점포')).toBeVisible()
    assert.equal(await manager.evaluate(() => document.documentElement.scrollWidth > innerWidth), false)
    if (process.env.UI_TEST_SCREENSHOT) await manager.screenshot({ path: process.env.UI_TEST_SCREENSHOT, fullPage: true })
    const empty = `ui29-empty-${randomUUID()}@example.test`
    sql(`INSERT INTO owner(email,signup_method,password_hash,display_name,created_at,updated_at) VALUES ('${empty}','EMAIL','${hash}','빈 점포 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))`)
    const emptyPage = await page()
    await login(emptyPage, 'owner', empty, password)
    await ownerLanding(emptyPage)
    await emptyPage.goto(origin + '/e2e/fixtures/staff-account.html')
    await expect(emptyPage.getByText('점포를 먼저 등록한 뒤 점원 계정을 생성해 주세요.', { exact: true })).toBeVisible()
    await expect(emptyPage.getByRole('button', { name: '계정 만들기', exact: true })).toHaveCount(0)
  })
  await regressionScenario('공백 ID의 필드 오류·입력 유지와 재시도·탭 전환의 오류 교체', async () => {
    const failed = await page()
    await login(failed, 'staff', '   ', password)
    const identity = failed.getByLabel('로그인 ID', { exact: true })
    await expect(identity).toHaveAttribute('aria-invalid', 'true')
    await expect(identity).toHaveValue('   ')
    await expect(failed.getByLabel('비밀번호', { exact: true })).toHaveValue(password)
    const description = await identity.getAttribute('aria-describedby')
    assert.ok(description)
    await expect(failed.locator(`[id="${description}"]`)).toBeVisible()
    await identity.fill(loginId)
    await failed.getByRole('button', { name: '로그인', exact: true }).click()
    await expect(failed.getByRole('alert')).toContainText('로그인 정보를 확인해 주세요.')
    await expect(failed.getByLabel('로그인 ID', { exact: true })).toHaveAttribute('aria-invalid', 'false')
    await failed.getByRole('button', { name: '점주', exact: true }).click()
    await expect(failed.getByRole('alert')).toHaveCount(0)
    await failed.getByRole('button', { name: '점원', exact: true }).click()
    await expect(failed.getByRole('alert')).toHaveCount(0)
  })
  await regressionScenario('로그인 실패 후 점주·점원 탭 전환 시 이전 오류 제거', async () => {
    const failed = await page()
    await login(failed, 'staff', loginId, 'wrong-password')
    await expect(failed.getByRole('alert').first()).toContainText('로그인 정보를 확인해 주세요.')
    await failed.getByRole('button', { name: '점주', exact: true }).click()
    await expect(failed.getByRole('alert')).toHaveCount(0)
    await failed.getByRole('button', { name: '점원', exact: true }).click()
    await expect(failed.getByRole('alert')).toHaveCount(0)
    await expect(failed.getByLabel('로그인 ID', { exact: true })).toHaveValue('')
  })
  await regressionScenario('동일 브라우저 두 탭에서 비밀번호 변경 후 로그인 폼 자동 표시', async () => {
    const multiId = 'multi-' + suffix
    await manager.evaluate(async ({ store, loginId, password }) => {
      const { createStaff } = await import('/src/api/staffApi.js')
      await createStaff({ storeId: store, loginId, displayName: '두 탭 검증 점원', password, canViewDashboard: true, canCorrectReceipt: false })
    }, { store, loginId: multiId, password })
    const first = await page()
    await login(first, 'staff', multiId, password)
    await expect(first).toHaveURL(staffLanding)
    const second = await first.context().newPage()
    await second.goto(origin + '/account')
    await expect(second.getByRole('main').getByText('두 탭 검증 점원', { exact: true })).toBeVisible()
    await first.goto(origin + '/account/password')
    await first.getByLabel('현재 비밀번호', { exact: true }).fill(password)
    await first.getByLabel('새 비밀번호', { exact: true }).fill('changed-multitab-password')
    await first.getByRole('button', { name: '비밀번호 변경', exact: true }).click()
    for (const tab of [first, second]) {
      await expect(tab).toHaveURL(origin + '/login')
      assert.equal(await tab.evaluate(() => JSON.parse(localStorage.getItem('stockflow.auth.state')).status), 'ended')
      await expect(tab.getByRole('heading', { name: '로그인', exact: true })).toBeVisible()
      await expect(tab.getByRole('button', { name: '로그인', exact: true })).toBeVisible()
      await expect(tab.getByRole('link', { name: '로그인으로 이동', exact: true })).toHaveCount(0)
    }
  })
  await regressionScenario('이전 비밀번호 변경 응답이 새 점주 로그인 세대와 화면을 종료하지 않는다', async () => {
    const first = await page()
    await login(first, 'staff', 'multi-' + suffix, 'changed-multitab-password')
    await expect(first).toHaveURL(staffLanding)
    await first.goto(origin + '/account/password')
    let responseReady, release
    const ready = new Promise(resolve => { responseReady = resolve })
    const gate = new Promise(resolve => { release = resolve })
    await first.route('**/api/staff/me/password', async route => {
      const response = await route.fetch()
      responseReady()
      await gate
      await route.fulfill({ response })
    })
    await first.getByLabel('현재 비밀번호', { exact: true }).fill('changed-multitab-password')
    await first.getByLabel('새 비밀번호', { exact: true }).fill('race-changed-password')
    const responseReceived = first.waitForResponse(response => response.url().endsWith('/api/staff/me/password'))
    await first.getByRole('button', { name: '비밀번호 변경', exact: true }).click()
    await ready
    const second = await first.context().newPage()
    let generation
    try {
      await login(second, 'owner', email, password)
      await ownerLanding(second)
      await second.goto(origin + '/account')
      await expect(second.getByRole('main').getByText('화면 검증 점주', { exact: true })).toBeVisible()
      generation = await second.evaluate(() => JSON.parse(localStorage.getItem('stockflow.auth.state')).generation)
    } finally { release() }
    await responseReceived
    await first.waitForLoadState('networkidle')
    // 기존 경로의 점주 접근 거절 또는 #33의 점주 첫 화면을 허용한다.
    await expect(first.getByText('점원 본인만 비밀번호를 변경할 수 있습니다.', { exact: true })
      .or(first.getByRole('main').getByText('화면 검증 점주', { exact: true }))
      .or(first.getByRole('heading', { name: '첫 설정', exact: true }))
      .or(first.getByRole('heading', { name: '점포 선택', exact: true }))).toBeVisible()
    await expect(second.getByRole('main').getByText('화면 검증 점주', { exact: true })).toBeVisible()
    for (const tab of [first, second]) {
      const current = await tab.evaluate(() => JSON.parse(localStorage.getItem('stockflow.auth.state')))
      assert.equal(current.status, 'ready')
      assert.equal(current.generation, generation)
      assert.notEqual(new URL(tab.url()).pathname, '/login')
    }
  })
  await regressionScenario('비밀번호 저장 후 로그인 종료 실패는 재로그인 후처리 오류로 표시', async () => {
    const failed = await page()
    await login(failed, 'staff', 'multi-' + suffix, 'race-changed-password')
    await expect(failed).toHaveURL(staffLanding)
    await failed.goto(origin + '/account/password')
    await expect(failed.getByLabel('현재 비밀번호', { exact: true })).toBeVisible()
    await failed.evaluate(() => {
      const original = navigator.locks.request.bind(navigator.locks)
      navigator.locks.request = (...args) => {
        navigator.locks.request = original
        return Promise.reject(new Error('검증용 잠금 실패'))
      }
    })
    await failed.getByLabel('현재 비밀번호', { exact: true }).fill('race-changed-password')
    await failed.getByLabel('새 비밀번호', { exact: true }).fill('postprocess-changed-password')
    const saved = failed.waitForResponse(response => response.url().endsWith('/api/staff/me/password'))
    await failed.getByRole('button', { name: '비밀번호 변경', exact: true }).click()
    assert.equal((await saved).status(), 204)
    await expect(failed.getByRole('alert')).toContainText('비밀번호는 변경되었지만 재로그인 처리를 완료하지 못했습니다.')
    await expect(failed.getByRole('alert')).not.toContainText('목록')
    await expect(failed.getByRole('link', { name: '로그인 화면으로 이동', exact: true })).toBeVisible()
    await expect(failed.getByLabel('새 비밀번호', { exact: true })).toHaveValue('')
  })
  await scenario('기존 점주 로그인·로그아웃이 두 탭의 로그인 폼으로 복귀', async () => {
    const first = await page()
    await login(first, 'owner', email, password)
    await ownerLanding(first)
    await first.goto(origin + '/account')
    const second = await first.context().newPage()
    await second.goto(origin + '/account')
    await expect(second.getByRole('button', { name: '로그아웃', exact: true })).toBeVisible()
    await first.getByRole('button', { name: '로그아웃', exact: true }).click()
    for (const tab of [first, second]) {
      await expect(tab).toHaveURL(origin + '/login')
      await expect(tab.getByRole('button', { name: '로그인', exact: true })).toBeVisible()
    }
  })
  assert.deepEqual(regressionFailures, [], '회귀 시나리오 실패')
  console.log(`실제 API 브라우저 검증 ${passed}개 통과`)
} finally {
  for (const context of contexts) await context.close()
  await browser.close()
}
