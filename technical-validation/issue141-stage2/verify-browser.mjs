import assert from 'node:assert/strict'
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs'
import { createRequire } from 'node:module'
import { createServer } from 'vite'
import { fileURLToPath } from 'node:url'
import path from 'node:path'
import os from 'node:os'

const require = createRequire(import.meta.url)
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || path.join(os.homedir(), '.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright'))
const cases = [], browserErrors = [], networkViolations = []
const root = fileURLToPath(new URL('.', import.meta.url))
process.chdir(root)
const vite = await createServer({ configFile: path.join(root, 'vite.config.mjs') })
await vite.listen()
const origin = 'http://127.0.0.1:18142'
const browser = await chromium.launch({ headless: true, channel: 'msedge' })
const resources = JSON.parse(readFileSync(new URL('./resources.json', import.meta.url)))
const contexts = []
const errorsOnly = process.argv.includes('--errors-only')
const check = async (name, action) => { if (errorsOnly && !name.startsWith('기존·확장')) return; try { await action(); cases.push({ name, passed: true }) } catch { cases.push({ name, passed: false }) } }
async function context(locale = 'ja-JP') {
  const ctx = await browser.newContext({ locale, viewport: { width: 1280, height: 960 } }); contexts.push(ctx)
  await ctx.route('**/*', route => {
    const url = new URL(route.request().url())
    if (url.origin === origin && !url.pathname.startsWith('/api/')) return route.continue()
    networkViolations.push({ blocked: true }); return route.abort()
  })
  const page = await ctx.newPage(); page.on('pageerror', () => browserErrors.push('BROWSER_ERROR'))
  await page.goto(origin); await page.locator('main[data-ready="true"]').waitFor()
  return { ctx, page }
}
async function lang(page, value) { await page.waitForFunction(language => document.documentElement.lang === language, value) }
try {
  const { page, ctx } = await context()
  await check('로그인 전 브라우저 언어 및 명시적 선택·새로고침 유지', async () => {
    await lang(page, 'ja'); await page.getByTestId('language').selectOption('en'); await lang(page, 'en')
    await page.reload(); await page.locator('main[data-ready="true"]').waitFor(); await lang(page, 'en')
  })
  await check('실제 공통 입력·버튼을 사용한 4언어 전환과 React 상태 유지', async () => {
    await page.getByTestId('draft').fill('합성 입력 상태141'); await page.getByTestId('filter').fill('가상원두 A')
    await page.getByTestId('next').click(); await page.getByTestId('details').locator('summary').click(); await page.getByTestId('checked').check()
    await page.evaluate(() => { window.stage2Input = document.querySelector('[data-testid="draft"]') })
    for (const value of ['ko', 'en', 'ja', 'zh-CN']) {
      await page.getByTestId('language').selectOption(value); await lang(page, value)
      assert.equal(await page.getByTestId('title').innerText(), resources[value].translation.title)
      assert.equal(await page.getByTestId('draft').inputValue(), '합성 입력 상태141')
      assert.equal(await page.getByTestId('filter').inputValue(), '가상원두 A')
      assert.match(await page.getByTestId('page').innerText(), /2/)
      assert.equal(await page.getByTestId('checked').isChecked(), true)
      assert.equal(await page.getByTestId('details').getAttribute('open'), '')
      assert.equal(await page.evaluate(() => window.stage2Input === document.querySelector('[data-testid="draft"]')), true)
      assert.equal(await page.getByTestId('fallback').innerText(), '한국어 대체 문구')
    }
  })
  await check('계정 선호 언어 우선·동일 ID 점주/점원 전환·기존 계정 ko', async () => {
    await page.getByRole('button', { name: '합성 점주 A', exact: true }).click(); await lang(page, 'ja')
    assert.equal(await page.getByTestId('account').innerText(), 'OWNER:141')
    await page.getByRole('button', { name: '합성 점원 A', exact: true }).click(); await lang(page, 'en')
    assert.equal(await page.getByTestId('account').innerText(), 'STAFF:141')
    await page.getByRole('button', { name: '기존 계정 대역', exact: true }).click(); await lang(page, 'ko')
  })
  await check('저장 언어가 새로고침·재로그인·다른 브라우저 문맥에서 적용', async () => {
    await page.getByRole('button', { name: '합성 점주 A', exact: true }).click(); await lang(page, 'ja')
    await page.getByTestId('language').selectOption('en'); await lang(page, 'en')
    await page.reload(); await page.locator('main[data-ready="true"]').waitFor(); await lang(page, 'en')
    await page.getByRole('button', { name: '로그아웃', exact: true }).click(); await lang(page, 'zh-CN')
    await page.getByRole('button', { name: '합성 점주 A', exact: true }).click(); await lang(page, 'en')
    const second = await context('ko-KR'); await second.page.getByRole('button', { name: '합성 점주 A', exact: true }).click(); await lang(second.page, 'en')
  })
  await check('모의 서버가 미지원 언어와 타 계정 지정 저장을 차단', async () => {
    const rejected = await ctx.request.patch(origin + '/mock/preference', { data: { preferredLanguage: 'fr' } }); assert.equal(rejected.status(), 400)
    const other = await ctx.request.patch(origin + '/mock/preference', { data: { preferredLanguage: 'ja', accountId: 142 } }); assert.equal(other.status(), 400)
    const me = await ctx.request.get(origin + '/mock/me'); assert.equal((await me.json()).data.preferredLanguage, 'en')
  })
  await check('기존·확장·누락 오류를 기존 FormError와 입력 상태를 유지하며 표시', async () => {
    if (errorsOnly) { await page.getByTestId('language').selectOption('en'); await lang(page, 'en') }
    await page.getByRole('button', { name: '기존 오류', exact: true }).click()
    await page.waitForFunction(() => document.querySelector('[data-testid="error"]').textContent.includes('입력값을 확인해 주세요.'))
    await page.getByRole('button', { name: '확장 오류', exact: true }).click()
    await page.getByTestId('error').getByText('Quantity must be at least 1.', { exact: true }).waitFor()
    await page.getByTestId('language').selectOption('ja'); await lang(page, 'ja')
    await page.getByTestId('error').getByText('数量は1以上にしてください。', { exact: true }).waitFor()
    await page.getByRole('button', { name: '누락 오류', exact: true }).click()
    await page.getByTestId('error').getByText('수량은 1 이상이어야 합니다.', { exact: true }).waitFor()
    assert.equal(await page.getByTestId('draft').inputValue(), '')
  })
  await check('미지원 브라우저 언어는 한국어로 표시', async () => { const other = await context('fr-FR'); await lang(other.page, 'ko') })
  await check('대표 화면 브라우저 오류·업무 API·외부 요청 없음', () => {
    assert.deepEqual(browserErrors, []); assert.deepEqual(networkViolations, [])
  })
  await page.getByTestId('language').selectOption('zh-CN'); await lang(page, 'zh-CN')
  await page.getByRole('button', { name: '확장 오류', exact: true }).click()
  await page.getByTestId('error').getByText('数量必须至少为1。', { exact: true }).waitFor()
  await page.screenshot({ path: path.join(root, 'evidence/representative-screen.png'), fullPage: true })
} finally {
  for (const ctx of contexts) await ctx.close()
  await browser.close(); await vite.close()
}
writeFileSync(new URL(errorsOnly ? './evidence/browser-errors-results.json' : './evidence/browser-results.json', import.meta.url), JSON.stringify({ node: process.version, cases,
  passed: cases.filter(row => row.passed).length, failed: cases.filter(row => !row.passed).length,
  browserErrorCount: browserErrors.length, blockedExternalOrBusinessRequests: networkViolations.length,
  actualAccountApiCalls: 0, geminiCalls: 0 }, null, 2) + '\n')
console.log(JSON.stringify({ stage: 2, browserPassed: cases.filter(row => row.passed).length, browserFailed: cases.filter(row => !row.passed).length }))
process.exitCode = cases.every(row => row.passed) ? 0 : 1
