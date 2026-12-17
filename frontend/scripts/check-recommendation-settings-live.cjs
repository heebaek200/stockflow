// 실행 전 schema.sql을 적용한 stockflow_issue51_api 전용 DB와 해당 DB의 백엔드·Vite를 기동한다.
// 기본 UI는 https://localhost:5178이며 독립 검증 계정만 생성·변경한다.
// RECOMMENDATION_KINDS=active|new|inactive(쉼표 구분), --closure-only/--faults-only/--empty-only로 검증 범위를 제한할 수 있다.
const assert = require('node:assert/strict')
const { execFileSync } = require('node:child_process')
const { readdirSync, mkdtempSync, writeFileSync, unlinkSync, rmdirSync } = require('node:fs')
const { tmpdir } = require('node:os')
const path = require('node:path')
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || process.env.USERPROFILE + '/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright')
const origin = process.env.RECOMMENDATION_UI_ORIGIN || 'https://localhost:5178'
function sql(statement) {
  try {
    return execFileSync('docker', ['exec', 'stockflow-issue27-mysql', 'mysql', '-uroot', '-pissue27-test-only',
      '--database=stockflow_issue51_api', '--default-character-set=utf8mb4', '--batch', '--raw', '--skip-column-names', `--execute=${statement}`],
    { encoding: 'utf8', windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] }).trim()
  } catch { throw new Error('이슈 #51 전용 DB 검증 작업에 실패했습니다.') }
}
const email = 'recommendation51@example.test', password = 'Sf51!Reorder2026'
const jarRoot = path.join(process.env.USERPROFILE, '.gradle/caches/modules-2/files-2.1/org.springframework.security/spring-security-crypto/7.1.1')
const cryptoJar = readdirSync(jarRoot).flatMap(dir => readdirSync(path.join(jarRoot, dir)).filter(file => file === 'spring-security-crypto-7.1.1.jar').map(file => path.join(jarRoot, dir, file)))[0]
const temporary = mkdtempSync(path.join(tmpdir(), 'stockflow-reorder-'))
const javaFile = path.join(temporary, 'TurnoverPassword.java')
writeFileSync(javaFile, 'import java.io.*; import org.springframework.security.crypto.bcrypt.BCrypt; class TurnoverPassword { public static void main(String[] args) throws Exception { System.out.print(BCrypt.hashpw(new BufferedReader(new InputStreamReader(System.in)).readLine(), BCrypt.gensalt())); } }')
let hash
try {
  hash = execFileSync('java', ['--class-path', cryptoJar, javaFile],
    { input: password + '\n', encoding: 'utf8', windowsHide: true, stdio: ['pipe', 'pipe', 'pipe'] }).trim()
} finally { unlinkSync(javaFile); rmdirSync(temporary) }
assert.match(hash, /^\$2/)

;(async () => {
  const browser = await chromium.launch({ headless: true, channel: 'msedge' })
  let passed = 0
  function seed(kind) {
    const address = kind === 'active' ? email : `recommendation51-${kind}@example.test`
    if (!sql(`SELECT id FROM owner WHERE email='${address}'`)) sql(`INSERT INTO owner(email,signup_method,password_hash,display_name,created_at,updated_at) VALUES('${address}','EMAIL','${hash}','추천 설정 검증 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))`)
    const id = sql(`SELECT id FROM owner WHERE email='${address}'`)
    sql(`UPDATE owner SET password_hash='${hash}' WHERE id=${id}`)
    if (kind !== 'new' && !sql(`SELECT id FROM payment WHERE owner_id=${id} LIMIT 1`)) {
      sql(`INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES(${id},'KAKAOPAY','recommendation51-${kind}','recommendation51-${kind}',9900,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)); INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES(${id},LAST_INSERT_ID(),DATE_SUB(UTC_TIMESTAMP(6),INTERVAL 31 DAY),DATE_SUB(UTC_TIMESTAMP(6),INTERVAL 31 DAY),DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 30 DAY))`)
    }
    if (kind !== 'new') sql(`UPDATE entitlement SET expires_at=${kind === 'active' ? 'DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 30 DAY)' : 'DATE_SUB(UTC_TIMESTAMP(6),INTERVAL 1 DAY)'} WHERE owner_id=${id}`)
    if (!sql(`SELECT id FROM store WHERE owner_id=${id} LIMIT 1`)) sql(`INSERT INTO store(owner_id,name,created_at,updated_at) VALUES(${id},'추천 설정 검증점',DATE_SUB(UTC_TIMESTAMP(6),INTERVAL 7 DAY),UTC_TIMESTAMP(6))`)
    const storeId = sql(`SELECT id FROM store WHERE owner_id=${id} ORDER BY id LIMIT 1`)
    return { address, ownerId: id, storeId }
  }
  async function login(page, address, staff = false) {
    await page.goto(`${origin}/login`)
    if (staff) await page.getByRole('button', { name: '점원', exact: true }).click()
    await page.getByLabel(staff ? '로그인 ID' : '이메일', { exact: true }).fill(address)
    await page.getByLabel('비밀번호', { exact: true }).fill(password)
    const response = page.waitForResponse(r => r.url().endsWith(staff ? '/api/auth/staff/login' : '/api/auth/owners/login'))
    await page.getByRole('button', { name: '로그인', exact: true }).click()
    const result = await response
    assert.equal(result.status(), 200)
    const token = (await result.json()).data.accessToken
    await page.waitForURL(/\/stores(?:\/\d+\/(onboarding|dashboard|work))?$/)
    return token
  }
  try {
    for (const kind of (process.env.RECOMMENDATION_KINDS || 'active,new,inactive').split(',')) {
      const account = seed(kind)
      const context = await browser.newContext({ ignoreHTTPSErrors: true, viewport: { width: 1440, height: 1000 } })
      const page = await context.newPage(), errors = []
      page.on('pageerror', error => errors.push(error.message))
      let token = await login(page, account.address)
      const base = `/stores/${account.storeId}`
      async function api(path, method = 'GET', data, expected = 200) {
        const response = await context.request.fetch(`${origin}/api${path}`, { method, data, headers: { Authorization: `Bearer ${token}` } })
        assert.equal(response.status(), expected, `${path}: ${await response.text()}`)
        return (await response.json()).data
      }
      if (kind === 'inactive' && !sql(`SELECT id FROM item WHERE store_id=${account.storeId}`)) {
        sql(`INSERT INTO item(store_id,name,base_unit,item_kind,created_at,updated_at) VALUES(${account.storeId},'검증 원두','G','INGREDIENT',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)); INSERT INTO stock_balance(store_id,item_id,quantity,version,created_at,updated_at) VALUES(${account.storeId},LAST_INSERT_ID(),0,0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))`)
      }
      let items = (await api(`${base}/items?size=100`)).items
      if (!items.length && kind !== 'inactive') {
        for (const [name, baseUnit] of [['검증 원두', 'G'], ['검증 우유', 'ML'], ['검증 컵', 'EA']]) await api(`${base}/items`, 'POST', { name, baseUnit, itemKind: 'INGREDIENT', defaultSaleUnitPrice: null, shortageThreshold: null, overstockThreshold: null }, 201)
        items = (await api(`${base}/items?size=100`)).items
      }
      const item = items[0], settingsPath = `${base}/items/${item.id}/reorder-settings`
      if (process.argv.includes('--faults-only') || process.argv.includes('--empty-only')) {
        await checkFaults(page, context, base, items, api)
        assert.deepEqual(errors, [])
        await context.close()
        continue
      }
      const today = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date())
      const closurePath = `${base}/usage-days/${today}/closure`
      if (!(kind === 'active' && process.argv.includes('--closure-only'))) {
        if (kind !== 'inactive') {
          await page.goto(`${origin}${base}/onboarding`)
          await page.locator('ol li').first().waitFor()
          const entry = page.locator('a[href$="/settings#reorder-settings"]')
          if (await entry.count()) await entry.click()
          else await page.goto(`${origin}${base}/settings#reorder-settings`)
          await page.waitForURL('**/settings#reorder-settings')
        } else await page.goto(`${origin}${base}/settings`)
        const reorder = page.getByRole('region', { name: '품목 추천 설정', exact: true })
        const seasons = page.getByRole('region', { name: '시즌 설정', exact: true })
        await reorder.getByLabel('추천 설정 품목').selectOption(String(item.id))
        await reorder.getByLabel('소비량 참조 기간 (일)', { exact: true }).waitFor()
        if (kind !== 'inactive') {
          for (const row of items) {
            await reorder.getByLabel('추천 설정 품목').selectOption(String(row.id))
            await reorder.getByLabel(`최소 주문 수량 (${row.baseUnit})`, { exact: true }).waitFor()
          }
          await reorder.getByLabel('추천 설정 품목').selectOption(String(item.id))
          await reorder.getByLabel('소비량 참조 기간 (일)', { exact: true }).fill('35')
          await reorder.getByLabel('커버 기간 (일)', { exact: true }).fill('8')
          await reorder.getByLabel(`최소 주문 수량 (${item.baseUnit})`, { exact: true }).fill('12')
          await reorder.getByLabel(`발주 단위 (${item.baseUnit})`, { exact: true }).fill('6')
          await reorder.getByRole('button', { name: '추천 설정 저장', exact: true }).click()
          await reorder.getByText('저장했습니다.', { exact: true }).waitFor()
          const value = await api(settingsPath)
          assert.equal(value.lookbackDays, 35); assert.equal(value.coverageDays, 8); assert.equal(value.minimumOrderQuantity, 12); assert.equal(value.orderMultiple, 6)
          await page.reload()
          await reorder.getByLabel('추천 설정 품목').selectOption(String(item.id))
          await page.waitForFunction(() => document.querySelector('[name="lookbackDays"]')?.value === '35')
          // 서버 validation 실패에서 입력 유지. 최소 수량은 서버의 64비트 정수 범위로 검증한다.
          await reorder.getByLabel(`최소 주문 수량 (${item.baseUnit})`, { exact: true }).fill('0')
          const failed = page.waitForResponse(r => r.url().endsWith('/reorder-settings') && r.request().method() === 'PUT')
          await reorder.getByRole('button', { name: '추천 설정 저장', exact: true }).click()
          assert.equal((await failed).status(), 400)
          assert.equal(await reorder.getByLabel(`최소 주문 수량 (${item.baseUnit})`, { exact: true }).inputValue(), '0')
          await reorder.getByLabel(`최소 주문 수량 (${item.baseUnit})`, { exact: true }).fill('12')
          await reorder.getByRole('link', { name: '첫 설정으로 돌아가기' }).click()
          const step = page.locator('li').filter({ hasText: '품목별 추천 기준을 확인' })
          await step.waitFor()
          const button = step.getByRole('button', { name: '설정 확인 완료', exact: true })
          if (await button.count()) { await button.click(); await step.getByLabel('완료', { exact: true }).waitFor() }
          const checklist = await api(`${base}/onboarding`)
          assert.ok(checklist.steps.find(row => row.stepCode === 'REORDER_SETTINGS').completedAt)
          await page.goto(`${origin}${base}/settings`)
        } else {
          assert.equal(await reorder.getByRole('button', { name: '추천 설정 저장', exact: true }).count(), 0)
          assert.equal(await reorder.getByLabel('소비량 참조 기간 (일)', { exact: true }).isDisabled(), true)
          const before = await api(settingsPath)
          await api(settingsPath, 'PUT', before, 403)
        }
        if (kind === 'active') {
          await seasons.getByRole('button', { name: '기본 시즌 목록 불러오기', exact: true }).click()
          await seasons.getByRole('button', { name: '시즌 전체 저장', exact: true }).click()
          await seasons.getByText('저장했습니다.', { exact: true }).waitFor()
          assert.equal((await api(`${base}/settings/seasons`)).seasons.length, 4)
          await seasons.getByLabel('시즌 2 시작 월', { exact: true }).fill('5')
          const overlap = page.waitForResponse(r => r.url().endsWith('/settings/seasons') && r.request().method() === 'PUT')
          await seasons.getByRole('button', { name: '시즌 전체 저장', exact: true }).click()
          assert.equal((await overlap).status(), 400)
          await seasons.getByText('다른 시즌과 날짜가 겹칩니다.', { exact: true }).waitFor()
          assert.equal(await seasons.getByLabel('시즌 2 시작 월', { exact: true }).inputValue(), '5')
          assert.equal((await api(`${base}/settings/seasons`)).seasons[1].startMonth, 6)
        } else {
          await seasons.getByText(/시즌 변경에는 유효한 이용권/).waitFor()
          assert.equal(await seasons.getByRole('button', { name: '시즌 전체 저장' }).count(), 0)
          await api(`${base}/settings/seasons`, 'PUT', { seasons: [] }, 403)
        }
      }
      await page.goto(`${origin}${base}/dashboard`)
      const closure = page.getByRole('region', { name: '일별 소비 입력 마감', exact: true })
      await closure.getByText('마감 상태:', { exact: false }).waitFor()
      assert.equal(await closure.getByLabel('마감 업무일 (한국)').inputValue(), today)
      if (kind === 'active') {
        await api(closurePath, 'PUT', { closed: false })
        await page.reload()
        await closure.getByRole('button', { name: '소비 입력 마감', exact: true }).click()
        await closure.getByRole('button', { name: '소비 마감 해제', exact: true }).waitFor()
        const closed = await api(closurePath)
        assert.equal(closed.closed, true); assert.ok(closed.closedAt)
        assert.equal((await api(closurePath, 'PUT', { closed: true })).closedAt, closed.closedAt)
        await page.getByRole('link', { name: '내 계정', exact: true }).click()
        const logout = page.getByRole('button', { name: '로그아웃', exact: true })
        await logout.click()
        token = await login(page, account.address)
        await page.goto(`${origin}${base}/dashboard`)
        await closure.getByRole('button', { name: '소비 마감 해제', exact: true }).click()
        await closure.getByRole('button', { name: '소비 입력 마감', exact: true }).waitFor()
        assert.deepEqual(await api(closurePath), { businessDate: today, closed: false, closedAt: null })
        // 점원은 실제 로그인과 대시보드 권한을 거쳐도 마감 영역을 보지 못한다.
        const staff = 'recommendation51-staff'
        if (!sql(`SELECT id FROM staff WHERE login_id='${staff}'`)) sql(`INSERT INTO staff(owner_id,login_id,password_hash,display_name,auth_version,created_at,updated_at) VALUES(${account.ownerId},'${staff}','${hash}','추천 검증 점원',0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)); INSERT INTO staff_assignment(staff_id,store_id,can_view_dashboard,can_correct_receipt,created_at,updated_at) VALUES(LAST_INSERT_ID(),${account.storeId},TRUE,FALSE,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))`)
        const staffContext = await browser.newContext({ ignoreHTTPSErrors: true }), staffPage = await staffContext.newPage()
        const staffToken = await login(staffPage, staff, true)
        await staffPage.goto(`${origin}${base}/dashboard`)
        await staffPage.getByRole('heading', { name: /대시보드/ }).waitFor()
        assert.equal(await staffPage.getByRole('region', { name: '일별 소비 입력 마감', exact: true }).count(), 0)
        const denied = await staffContext.request.put(`${origin}/api${closurePath}`, { headers: { Authorization: `Bearer ${staffToken}` }, data: { closed: true } })
        assert.equal(denied.status(), 403)
        await staffContext.close()
      } else {
        assert.equal(await closure.getByRole('button', { name: /소비.*마감/ }).count(), 0)
        await api(closurePath, 'PUT', { closed: true }, 403)
      }
      assert.deepEqual(errors, [])
      console.log(`통과: ${kind} 실제 로그인·설정 저장/조회·시즌·마감 권한 및 첫 설정 연결`)
      passed++
      await context.close()
    }
    console.log(passed ? `완료: 실제 API 연동 ${passed}개 이용권 상태 검증` : '완료: 실제 API 연동 보완 검증')
  } finally { await browser.close() }
})().catch(error => { console.error(error); process.exitCode = 1 })

/** 실패는 브라우저 경계에서 주입하고 정상 응답은 실제 API에서 받는다. */
async function checkFaults(page, context, base, items, api) {
  const first = items[0], second = items[1]
  const panel = page.getByRole('region', { name: '품목 추천 설정', exact: true })
  if (!process.argv.includes('--empty-only')) {
    await page.goto(`${origin}${base}/settings`)
    await panel.getByLabel('추천 설정 품목').selectOption(String(first.id))
    await panel.getByLabel('소비량 참조 기간 (일)', { exact: true }).fill('41')
    await page.route('**/reorder-settings', route => route.request().method() === 'PUT'
      ? route.fulfill({ status: 500, contentType: 'application/json', body: JSON.stringify({ status: 500, code: 'INTERNAL_ERROR', message: '검증용 저장 실패', data: null, errors: [] }) })
      : route.continue())
    await panel.getByRole('button', { name: '추천 설정 저장', exact: true }).click()
    await panel.getByText('검증용 저장 실패', { exact: true }).waitFor()
    assert.equal(await panel.getByLabel('소비량 참조 기간 (일)', { exact: true }).inputValue(), '41')
    await page.unroute('**/reorder-settings')
    assert.equal((await api(`${base}/items/${first.id}/reorder-settings`)).lookbackDays, 35)
    console.log('통과: 저장 500 오류와 입력 유지·서버 저장값 보존')

    await page.route('**/reorder-settings', route => route.fulfill({ status: 500, contentType: 'application/json', body: JSON.stringify({ status: 500, code: 'INTERNAL_ERROR', message: '검증용 조회 실패', data: null, errors: [] }) }))
    await panel.getByLabel('추천 설정 품목').selectOption(String(second.id))
    await panel.getByText('검증용 조회 실패', { exact: true }).waitFor()
    assert.equal(await panel.getByRole('button', { name: '추천 설정 저장', exact: true }).count(), 0)
    await page.unroute('**/reorder-settings')
    await panel.getByRole('button', { name: '다시 불러오기', exact: true }).click()
    await panel.getByLabel(`최소 주문 수량 (${second.baseUnit})`, { exact: true }).waitFor()
    console.log('통과: 조회 500 이후 실제 API 재시도 복구')

    let release, notify
    const arrived = new Promise(resolve => { notify = resolve })
    const wait = new Promise(resolve => { release = resolve })
    await page.route(`**/items/${first.id}/reorder-settings`, async route => {
      const response = await route.fetch()
      notify()
      await wait
      await route.fulfill({ response })
    })
    await panel.getByLabel('추천 설정 품목').selectOption(String(first.id))
    await arrived
    await panel.getByText('설정을 불러오는 중입니다.', { exact: true }).waitFor()
    await panel.getByLabel('추천 설정 품목').selectOption(String(second.id))
    await panel.getByLabel(`최소 주문 수량 (${second.baseUnit})`, { exact: true }).waitFor()
    const late = page.waitForResponse(r => r.url().endsWith(`/items/${first.id}/reorder-settings`))
    release()
    await late
    await page.unroute(`**/items/${first.id}/reorder-settings`)
    assert.equal(await panel.getByLabel('추천 설정 품목').inputValue(), String(second.id))
    assert.equal(await panel.getByLabel('소비량 참조 기간 (일)', { exact: true }).inputValue(), '28')
    console.log('통과: 실제 조회 지연 중 로딩·품목 전환 후 이전 응답 폐기')

    // 브라우저에 남아 있는 ACTIVE 정보보다 서버의 최신 만료 판정이 우선한다.
    const owner = sql(`SELECT owner_id FROM store WHERE id=${base.split('/').at(-1)}`)
    sql(`UPDATE entitlement SET expires_at=DATE_SUB(UTC_TIMESTAMP(6),INTERVAL 1 DAY) WHERE owner_id=${owner}`)
    try {
      await panel.getByLabel('소비량 참조 기간 (일)', { exact: true }).fill('42')
      const denied = page.waitForResponse(r => r.url().endsWith('/reorder-settings') && r.request().method() === 'PUT')
      await panel.getByRole('button', { name: '추천 설정 저장', exact: true }).click()
      assert.equal((await denied).status(), 403)
      await panel.getByText(/입력값은 유지됩니다/).waitFor()
      assert.equal(await panel.getByLabel('소비량 참조 기간 (일)', { exact: true }).inputValue(), '42')
      assert.equal(await panel.getByRole('button', { name: '추천 설정 저장', exact: true }).count(), 0)
    } finally {
      sql(`UPDATE entitlement SET expires_at=DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 30 DAY) WHERE owner_id=${owner}`)
    }
    console.log('통과: 편집 중 실제 이용권 만료 403·입력 유지·추가 쓰기 제한')
  }

  const stores = (await api('/stores?size=100')).items
  let empty = stores.find(row => row.name === '추천 설정 빈 점포')
  if (!empty) empty = await api('/stores', 'POST', { name: '추천 설정 빈 점포', areaCode: null, salesBand: null, sizeBand: null }, 201)
  await page.goto(`${origin}/stores`)
  await page.getByRole('button', { name: '추천 설정 빈 점포 열기', exact: true }).click()
  await page.waitForURL(new RegExp(`/stores/${empty.id}/(onboarding|dashboard)$`))
  await page.goto(`${origin}/stores/${empty.id}/settings`)
  await panel.getByText('품목 등록하기', { exact: true }).waitFor()
  assert.equal(await panel.getByLabel('추천 설정 품목').count(), 0)
  assert.equal(await panel.getByLabel('소비량 참조 기간 (일)', { exact: true }).count(), 0)
  await page.setViewportSize({ width: 390, height: 844 })
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true)
  console.log('통과: 실제 점포 전환 후 이전 편집값 제거·빈 품목 안내·모바일 너비')
}


