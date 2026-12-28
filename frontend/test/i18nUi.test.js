import assert from 'node:assert/strict'
import test, { after, beforeEach, afterEach } from 'node:test'
import React, { act, useSyncExternalStore } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'
import { dialogHarness } from './support/dialogs.js'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/owner-posts?title=original&page=2' })
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) Object.defineProperty(globalThis, name, { configurable: true, value: dom.window[name] })
Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { languages: ['en-US'], userAgent: window.navigator.userAgent, locks: { request: (_name, action) => action() } } })
globalThis.BroadcastChannel = class { addEventListener() {} removeEventListener() {} postMessage() {} close() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
const dialogs = await dialogHarness(vite, window)
const { LanguageBoundary, LanguageSelector, TranslationContext, useTranslationContext } = await vite.ssrLoadModule('/src/i18n/LanguageBoundary.jsx')
const { TranslatedText } = await vite.ssrLoadModule('/src/i18n/TranslatedText.jsx')
const { createTranslationScope } = await vite.ssrLoadModule('/src/i18n/translationScope.js')
const { ItemEditorForm } = await vite.ssrLoadModule('/src/pages/items/ItemEditorForm.jsx')
const { OwnerBoardPage } = await vite.ssrLoadModule('/src/pages/board/OwnerBoardPage.jsx')
const { RecommendationResult } = await vite.ssrLoadModule('/src/pages/recommendations/RecommendationResult.jsx')
const { sendVerification } = await vite.ssrLoadModule('/src/api/authApi.js')
const { requestTranslations } = await vite.ssrLoadModule('/src/api/translationApi.js')
const { categories } = await vite.ssrLoadModule('/src/pages/board/board.js')
const { signIn, getSessionSnapshot, subscribeSession } = await vite.ssrLoadModule('/src/auth/session.js')
const { markStoreSelected } = await vite.ssrLoadModule('/src/pages/stores/storeSelectionState.js')
const { default: i18n, t, languageStorageKey } = await vite.ssrLoadModule('/src/i18n/index.js')
const { useTranslation } = await import('react-i18next')
const target = document.getElementById('root')
const jsonResponse = (data, status = 200) => new Response(JSON.stringify(status < 400 ? { data } : data), { status, headers: { 'Content-Type': 'application/json' } })
const deferred = () => { let resolve; const promise = new Promise(yes => { resolve = yes }); return { promise, resolve } }
let root, account, failSave, delayedSave, translationCalls, rawTranslationBodies, verificationCalls, recommendationReads, savedResult, listCalls, contexts
const board = { base: '/owner-posts', title: 'Board', categories, requireOwner: true, api: { async list() {
  listCalls++
  return { page: 2, size: 20, totalElements: 60, items: Array.from({ length: 20 }, (_, index) => ({ id: String(index + 1), title: `원문 ${index + 1}`,
    category: 'INFO', authorName: '합성 작성자', createdAt: '2026-12-28T00:00:00Z', translationSourceVersion: '1' })) }
} } }
function Harness({ showBoard = true }) {
  useTranslation()
  const auth = useSyncExternalStore(subscribeSession, getSessionSnapshot)
  const context = useTranslationContext(); contexts.push(context)
  return React.createElement(React.Fragment, null,
    React.createElement(LanguageSelector, { account: auth.status === 'authenticated' ? auth.account : null }),
    React.createElement(ItemEditorForm, { onSave() {} }),
    showBoard && React.createElement(OwnerBoardPage, { account: auth.account ?? account, boardRoute: { screen: 'list' }, board }))
}
async function mount(showBoard = true) {
  root = createRoot(target)
  await act(async () => root.render(React.createElement(LanguageBoundary, null, dialogs.wrap(React.createElement(Harness, { showBoard })))))
  await settle()
}
async function settle() { await act(async () => { await new Promise(resolve => setImmediate(resolve)) }) }
async function selectLanguage(value) {
  await act(async () => { const select = target.querySelector('.language-selector select'); select.value = value; select.dispatchEvent(new window.Event('change', { bubbles: true })) })
  await settle()
}
async function editInput(input, value) {
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(input, value)
    input.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
}
async function login(preferredLanguage = 'en', accountId = '7') {
  account = { accountId, displayName: '합성 점주', role: 'OWNER', preferredLanguage, entitlementActive: true, ownerContext: { entitlementState: 'ACTIVE' } }
  await act(async () => signIn('owner', { email: 'synthetic@example.test', password: 'not-a-real-password' }))
  await settle()
}
beforeEach(async () => {
  account = { accountId: '7', role: 'OWNER', preferredLanguage: 'en' }
  failSave = false; delayedSave = null; translationCalls = []; rawTranslationBodies = []; verificationCalls = []; recommendationReads = []; savedResult = null; listCalls = 0; contexts = []
  history.replaceState({}, '', '/owner-posts?title=original&page=2')
  globalThis.fetch = async (input, options = {}) => {
    const url = new URL(input, location.origin)
    if (url.pathname === '/api/auth/owners/login') {
      const payload = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
      return jsonResponse({ accessToken: `header.${payload}.signature`, expiresIn: 900 })
    }
    if (url.pathname === '/api/auth/me') return jsonResponse(account)
    if (url.pathname === '/api/auth/me/preferred-language') {
      if (delayedSave) return delayedSave.promise
      if (failSave) return jsonResponse({ code: 'INTERNAL_ERROR', message: '원래 서버 오류', messageKey: 'error.request.failed' }, 500)
      const language = JSON.parse(options.body).preferredLanguage; account = { ...account, preferredLanguage: language }
      return jsonResponse({ preferredLanguage: language })
    }
    if (url.pathname === '/api/translations') {
      rawTranslationBodies.push(options.body)
      const body = JSON.parse(options.body); translationCalls.push(body)
      return jsonResponse({ items: body.targets.flatMap(value => value.fields.map(field => ({ resourceType: value.resourceType, resourceId: value.resourceId,
        sourceVersion: value.sourceVersion, field, targetLanguage: body.targetLanguage, status: 'COMPLETED', translationId: value.resourceId,
        translatedText: `<img src=x onerror="unsafe()"> ${body.targetLanguage} ${value.resourceId}` }))) })
    }
    if (url.pathname === '/api/auth/owners/email-verifications') {
      verificationCalls.push({ ...JSON.parse(options.body), headers: options.headers }); return jsonResponse({ verificationId: 'synthetic-only' }, 202)
    }
    if (/^\/api\/stores\/21\/recommendations\/77$/.test(url.pathname)) {
      assert.equal(options.method, 'GET'); recommendationReads.push(url.searchParams.get('language'))
      return jsonResponse({ ...savedResult, localizedExplanation: '保存された計算根拠による説明', explanationLanguage: url.searchParams.get('language'), explanationFallback: false })
    }
    if (/\/items\/55$/.test(url.pathname)) return jsonResponse({ id: '55', name: '合成品目', translationSourceVersion: '1' })
    throw Error(`대역에 정의하지 않은 요청: ${url.pathname}`)
  }
  await i18n.changeLanguage('en')
})
afterEach(async () => { if (root) { await act(async () => root.unmount()); root = null } })
after(async () => { await vite.close(); window.close() })

test('로그인 전 명시 언어보다 로그인 후 계정 언어를 우선하고 저장 실패는 선택을 바꾸지 않는다', async () => {
  localStorage.setItem(languageStorageKey, 'ja')
  await login('en'); await mount(false)
  assert.equal(document.documentElement.lang, 'en')
  failSave = true; await selectLanguage('ja')
  assert.equal(i18n.resolvedLanguage, 'en')
  assert.equal(target.querySelector('.language-selector select').value, 'en')
  assert.ok(target.textContent.includes(t('language.saveFailed')))
  failSave = false; await selectLanguage('ja')
  assert.equal(getSessionSnapshot().account.preferredLanguage, 'ja')
  assert.equal(document.documentElement.lang, 'ja')
})
test('언어 변경은 실제 품목 폼 입력·검색 조건·페이지·원문 순서를 유지하고 목록 20건을 배치한다', async () => {
  await login('en'); await mount()
  const name = target.querySelector('input[name="name"]'), search = target.querySelector('input[name="keyword"]')
  await editInput(name, '사용자가 편집한 원문')
  await editInput(search, '저장하지 않은 검색어')
  const initialLocation = location.href
  assert.equal(translationCalls.length, 1); assert.equal(translationCalls[0].targets.length, 20)
  assert.equal(listCalls, 1)
  assert.equal(target.querySelector('img[onerror]'), null)
  assert.ok(target.querySelector('.board-rows').textContent.includes('<img src=x'))
  const before = contexts.at(-1), firstKey = before.scope.keyOf({ resourceType: 'OWNER_POST', resourceId: '1', sourceVersion: '1', fields: ['title'] })
  assert.equal(before.scope.get(firstKey).status, 'COMPLETED')
  await selectLanguage('ja')
  assert.equal(name, target.querySelector('input[name="name"]'))
  assert.equal(name.value, '사용자가 편집한 원문'); assert.equal(search.value, '저장하지 않은 검색어')
  assert.equal(location.href, initialLocation); assert.equal(listCalls, 1)
  assert.equal(before.scope.get(firstKey), undefined)
  assert.deepEqual(translationCalls[1].targets.map(row => String(row.resourceId)), translationCalls[0].targets.map(row => String(row.resourceId)))
  const calls = translationCalls.length
  await act(async () => target.querySelector('.translation-controls button').click()); await settle()
  assert.ok(target.querySelector('.board-rows strong').textContent.includes('원문 1'))
  await act(async () => target.querySelector('.translation-controls button').click()); await settle()
  assert.equal(translationCalls.length, calls)
})
test('계정·점포 전환은 이전 완료 캐시를 비우고 저장 지연 응답도 새 계정에 적용하지 않는다', async () => {
  await login('en'); await mount()
  const before = contexts.at(-1)
  delayedSave = deferred()
  const selector = target.querySelector('.language-selector select')
  await act(async () => { selector.value = 'ja'; selector.dispatchEvent(new window.Event('change', { bubbles: true })) })
  await login('zh-CN', '8')
  delayedSave.resolve(jsonResponse({ preferredLanguage: 'ja' })); await settle()
  assert.equal(i18n.resolvedLanguage, 'zh-CN'); assert.equal(getSessionSnapshot().account.accountId, '8')
  assert.equal(before.scope.get(before.scope.keyOf(translationCalls[0].targets[0])), undefined)
  const old = contexts.at(-1)
  await act(async () => {
    markStoreSelected('8', '22')
    window.dispatchEvent(new window.StorageEvent('storage', { key: 'stockflow.selected-store.8', newValue: '22' }))
  }); await settle()
  assert.equal(contexts.at(-1).storeId, '22'); assert.notEqual(contexts.at(-1).scope, old.scope)
  assert.equal(old.scope.get(old.scope.keyOf(translationCalls.at(-1).targets[0])), undefined)
})
test('대기·한도·공급자·승인 실패는 원문을 유지하고 접근 오류는 원문·번역을 숨긴다', async () => {
  const value = { resourceType: 'OWNER_POST', resourceId: '1', sourceVersion: '1', fields: ['title'] }
  root = createRoot(target)
  for (const reasonCode of [null, 'QUOTA_LIMITED', 'PROVIDER_UNAVAILABLE', 'TRANSMISSION_NOT_APPROVED']) {
    const scope = createTranslationScope({ language: 'en', request: async () => ({ items: [{ resourceType: 'OWNER_POST', resourceId: '1', sourceVersion: '1', field: 'title', targetLanguage: 'en',
      status: reasonCode ? 'UNAVAILABLE' : 'PENDING', reasonCode, translationId: '1' }] }), read: async () => { throw { status: 403 } } })
    await act(async () => root.render(React.createElement(TranslationContext.Provider, { value: { scope, authenticated: true, language: 'en' } },
      React.createElement(TranslatedText, { source: '항상 유지할 원문', target: value }))))
    await settle(); assert.ok(target.textContent.includes('항상 유지할 원문'))
    if (!reasonCode) { await act(async () => scope.check(scope.keyOf(value))); assert.ok(!target.textContent.includes('항상 유지할 원문')) }
    scope.dispose()
  }
})
test('가입 전 선택 언어를 인증 요청에 보내며 기존 인증 본문과 공개 요청을 유지한다', async () => {
  for (const language of ['ko', 'en', 'ja', 'zh-CN']) {
    await i18n.changeLanguage(language)
    await sendVerification('synthetic@example.test')
    const request = verificationCalls.at(-1)
    assert.equal(request.language, language); assert.equal(request.email, 'synthetic@example.test')
    assert.equal(request.headers.Authorization, undefined)
  }
})
test('번역 요청에는 원문·승인 주장을 보내지 않고 64비트 식별자·버전을 그대로 직렬화한다', async () => {
  await login('en')
  await requestTranslations('en', [{ resourceType: 'OWNER_POST', resourceId: '9007199254740993', sourceVersion: '9007199254740995', fields: ['title'],
    source: '전송하면 안 되는 원문', approved: true }])
  const raw = rawTranslationBodies.at(-1)
  assert.ok(raw.includes('"resourceId":9007199254740993')); assert.ok(raw.includes('"sourceVersion":9007199254740995'))
  assert.ok(!raw.includes('source"')); assert.ok(!raw.includes('approved')); assert.ok(!raw.includes('전송하면 안 되는'))
})
test('추천 설명 언어 변경은 저장 이력 GET만 수행하고 원문·수량·기준 단위를 유지한다', async () => {
  await login('en'); markStoreSelected('7', '21')
  savedResult = { id: '77', itemId: '55', expectedReceiptOn: '2027-01-02', targetMonth: '2027-01', calculatedAt: '2026-12-28T00:00:00Z',
    recommendedQuantity: '9007199254740993', unit: 'G', sourceType: 'STORE_HISTORY', warnings: [], dayTypeDemands: [], calculation: null,
    explanation: '항상 보존할 기본 설명', aiExplanation: '항상 보존할 AI 원문', localizedExplanation: 'Saved English explanation', explanationLanguage: 'en', explanationFallback: false }
  function Saved() {
    useTranslation(); const auth = useSyncExternalStore(subscribeSession, getSessionSnapshot)
    return React.createElement(React.Fragment, null, React.createElement(LanguageSelector, { account: auth.account }),
      React.createElement(RecommendationResult, { result: savedResult, itemName: '合成品目', historical: true }))
  }
  root = createRoot(target)
  await act(async () => root.render(React.createElement(LanguageBoundary, null, React.createElement(Saved))))
  await settle(); assert.equal(recommendationReads.length, 0)
  await selectLanguage('ja')
  assert.deepEqual(recommendationReads, ['ja'])
  assert.ok(target.textContent.includes('保存された計算根拠による説明'))
  assert.ok(target.textContent.includes('항상 보존할 기본 설명')); assert.ok(target.textContent.includes('항상 보존할 AI 원문'))
  assert.equal(savedResult.recommendedQuantity, '9007199254740993'); assert.equal(savedResult.unit, 'G')
})
