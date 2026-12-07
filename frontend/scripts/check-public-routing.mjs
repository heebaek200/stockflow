import assert from 'node:assert/strict'
import test from 'node:test'
import { createRequire } from 'node:module'
import { randomUUID } from 'node:crypto'
import { mkdir, writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import path from 'node:path'
import { createServer } from 'vite'

// 실행: npm run test:routing. Playwright와 Chromium을 준비한다.
// 외부 설치본은 PLAYWRIGHT_MODULE, 브라우저는 PLAYWRIGHT_EXECUTABLE로 지정할 수 있다.
// 인증 API만 대체하며 실제 App·인증 초기화·페이지 이동을 Chromium에서 실행한다.
const require = createRequire(import.meta.url)
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || 'playwright')
const { expect } = require((process.env.PLAYWRIGHT_MODULE || 'playwright') + '/test')
const frontend = fileURLToPath(new URL('../', import.meta.url))
const output = path.resolve(frontend, '../build/public-routing')

await test('공개 페이지와 보호 페이지 라우팅 회귀', async suite => {
  await mkdir(output, { recursive: true })
  const results = []
  const server = await createServer({
    root: frontend,
    configFile: path.join(frontend, 'vite.config.js'),
    cacheDir: path.join(output, 'vite-cache'),
    server: { port: 0, strictPort: false },
  })
  let browser
  suite.after(async () => {
    if (browser) await browser.close()
    await server.close()
    await writeFile(path.join(output, 'results.json'), JSON.stringify(results, null, 2))
  })
  await server.listen()
  const origin = `https://localhost:${server.httpServer.address().port}`
  browser = await chromium.launch({
    headless: true,
    ...(process.env.PLAYWRIGHT_EXECUTABLE ? { executablePath: process.env.PLAYWRIGHT_EXECUTABLE } : {}),
  })

  async function check(name, options, verify) {
    await suite.test(name, async () => {
      const context = await browser.newContext({ ignoreHTTPSErrors: true })
      let loggedIn = false, releaseRefresh
      const refreshGate = options.holdRefresh ? new Promise(resolve => { releaseRefresh = resolve }) : undefined
      const calls = [], errors = []
      const token = `e30.${Buffer.from(JSON.stringify({ sid: randomUUID() })).toString('base64url')}.test`
      context.on('page', page => page.on('pageerror', error => errors.push(error.message)))
      if (options.ended) await context.addInitScript(() => {
        if (location.protocol === 'https:' && !localStorage.getItem('stockflow.auth.state')) {
          localStorage.setItem('stockflow.auth.state', JSON.stringify({
            generation: crypto.randomUUID(), version: 0, status: 'ended',
          }))
        }
      })
      await context.route(origin + '/api/**', async route => {
        const pathname = new URL(route.request().url()).pathname
        calls.push(pathname)
        const json = data => route.fulfill({ contentType: 'application/json', body: JSON.stringify({ data }) })
        if (pathname.endsWith('/login')) { loggedIn = true; return json({ accessToken: token, expiresIn: 900 }) }
        if (pathname.endsWith('/logout')) { loggedIn = false; return route.fulfill({ status: 204 }) }
        if (pathname.endsWith('/refresh')) {
          if (refreshGate) await refreshGate
          if (loggedIn) return json({ accessToken: token, expiresIn: 900 })
        }
        if (pathname.endsWith('/me') && loggedIn) {
          return json({ accountId: 1, displayName: '라우팅 검증 점주', role: 'OWNER', entitlementActive: false })
        }
        return route.fulfill({ status: 401, contentType: 'application/json', body: JSON.stringify({ code: 'UNAUTHENTICATED' }) })
      })
      const page = await context.newPage()
      const heading = name => page.getByRole('heading', { name, exact: true })
      const metadata = () => page.evaluate(() => JSON.parse(localStorage.getItem('stockflow.auth.state')))
      const signup = async () => {
        await page.getByRole('link', { name: '점주 가입', exact: true }).click()
        await expect(heading('점주 가입')).toBeVisible()
        await expect(page).toHaveURL(origin + '/signup')
      }
      const login = async () => {
        await page.goto(origin + '/login')
        await page.getByLabel('이메일', { exact: true }).fill('routing@example.test')
        await page.getByLabel('비밀번호', { exact: true }).fill('password123')
        await page.getByRole('button', { name: '로그인', exact: true }).click()
        await expect(heading('내 계정')).toBeVisible()
        await expect(page).toHaveURL(origin + '/account')
      }
      try {
        await verify({ page, heading, metadata, signup, login, calls, releaseRefresh })
        assert.deepEqual(errors, [])
        results.push({ name, status: '통과' })
      } catch (error) {
        results.push({ name, status: '실패', error: error.message })
        await page.screenshot({ path: path.join(output, 'failure.png'), fullPage: true })
        throw error
      } finally {
        releaseRefresh?.()
        await context.close()
      }
    })
  }

  await check('인증 저장 상태 없이 직접 접근과 가입 링크 모두 /signup을 유지한다', {}, async ({ page, heading, signup, calls }) => {
    await page.goto(origin + '/signup')
    await expect(heading('점주 가입')).toBeVisible()
    await expect(page).toHaveURL(origin + '/signup')
    await page.goto(origin + '/login')
    await signup()
    assert.deepEqual(calls, [])
  })
  await check('ended 세대가 남아 있어도 직접 접근과 가입 링크 모두 /signup을 유지한다', { ended: true }, async ({ page, heading, metadata, signup, calls }) => {
    await page.goto(origin + '/signup')
    await expect(heading('점주 가입')).toBeVisible()
    const previous = await metadata()
    await page.goto(origin + '/login')
    await signup()
    assert.deepEqual(await metadata(), previous)
    assert.deepEqual(calls, [])
  })
  await check('로그아웃 뒤 ended 세대를 보존하면서 /signup을 연다', {}, async ({ page, heading, metadata, signup, login }) => {
    await login()
    await page.getByRole('button', { name: '로그아웃', exact: true }).click()
    await expect(heading('로그인')).toBeVisible()
    const previous = await metadata()
    assert.equal(previous.status, 'ended')
    await signup()
    assert.deepEqual(await metadata(), previous)
  })
  await check('인증 복구 401로 /login에 돌아온 뒤 /signup을 연다', {}, async ({ page, heading, metadata, signup, calls }) => {
    await page.goto(origin + '/account')
    await expect(heading('로그인')).toBeVisible()
    await expect(page).toHaveURL(origin + '/login')
    assert.equal((await metadata()).status, 'ended')
    assert.deepEqual(calls, ['/api/auth/refresh'])
    await signup()
    assert.deepEqual(calls, ['/api/auth/refresh'])
  })
  await check('비인증 /account는 복구 중에도 계정 화면을 노출하지 않고 401 뒤 /login으로 이동한다', { holdRefresh: true }, async ({ page, heading, releaseRefresh }) => {
    await page.goto(origin + '/account')
    await expect(page.getByText('계정 정보를 확인하는 중입니다.', { exact: true })).toBeVisible()
    await expect(heading('내 계정')).toHaveCount(0)
    releaseRefresh()
    await expect(heading('로그인')).toBeVisible()
    await expect(page).toHaveURL(origin + '/login')
  })
  await check('ended 상태로 /account에 접근하면 계정 화면 대신 /login을 연다', { ended: true }, async ({ page, heading, calls }) => {
    await page.goto(origin + '/account')
    await expect(heading('로그인')).toBeVisible()
    await expect(heading('내 계정')).toHaveCount(0)
    await expect(page).toHaveURL(origin + '/login')
    assert.deepEqual(calls, [])
  })
  await check('인증된 사용자의 /login·/signup은 기존 /account 동선을 유지한다', {}, async ({ page, heading, login }) => {
    await login()
    for (const publicPath of ['/signup', '/login']) {
      await page.goto(origin + publicPath)
      await expect(heading('내 계정')).toBeVisible()
      await expect(page).toHaveURL(origin + '/account')
      await expect(page.getByText('라우팅 검증 점주', { exact: true })).toBeVisible()
    }
  })
})
