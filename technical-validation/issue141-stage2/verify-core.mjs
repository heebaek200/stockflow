import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'
import { createInstance } from 'i18next'
import { resolveLanguage, normalize, errorText, supported } from './src/language.mjs'
import { compatibleRequest } from './src/compatibleRequest.mjs'
import { request } from '../../frontend/src/api/http.js'
import { ApiError } from '../../frontend/src/api/ApiError.js'

const resources = JSON.parse(readFileSync(new URL('./resources.json', import.meta.url)))
const wires = JSON.parse(readFileSync(new URL('./evidence/wire-fixtures.json', import.meta.url)))
const i18n = createInstance()
await i18n.init({ resources, fallbackLng: 'ko', supportedLngs: supported, load: 'currentOnly', lng: 'ko', interpolation: { escapeValue: false } })
const cases = []
const check = async (name, action) => { try { await action(); cases.push({ name, passed: true }) } catch { cases.push({ name, passed: false }) } }
await check('로그인 전 선택·브라우저·한국어 순서와 미지원 언어 처리', () => {
  assert.equal(resolveLanguage({ selected: 'en', browser: ['ja-JP'] }), 'en')
  assert.equal(resolveLanguage({ browser: ['ja-JP'] }), 'ja')
  assert.equal(resolveLanguage({ browser: ['fr-FR'] }), 'ko')
  assert.equal(resolveLanguage({ selected: 'fr', browser: ['en-US'] }), 'ko')
  assert.equal(normalize('zh-CN'), 'zh-CN'); assert.equal(normalize('zh-TW'), 'ko')
})
await check('로그인 계정 우선·기존 계정 기본 ko·동일 ID의 역할 구분', () => {
  for (const preferredLanguage of supported) assert.equal(resolveLanguage({ account: { preferredLanguage }, selected: 'ko', browser: ['ko'] }), preferredLanguage)
  assert.equal(resolveLanguage({ account: {}, selected: 'ja', browser: ['en'] }), 'ko')
})
await check('4개 언어 고정 문구와 누락 리소스의 한국어 대체', async () => {
  for (const lang of supported) {
    await i18n.changeLanguage(lang)
    assert.equal(i18n.t('title'), resources[lang].translation.title)
    assert.equal(i18n.t('onlyKo'), resources.ko.translation.onlyKo)
  }
})
const originalFetch = globalThis.fetch
try {
  let envelope = wires.legacy
  globalThis.fetch = async () => new Response(JSON.stringify(envelope), { status: 400, headers: { 'content-type': 'application/json' } })
  await check('기존 업무 http.js가 기존 오류 계약을 그대로 읽음', async () => {
    await assert.rejects(request('/mock/error/legacy'), error => error instanceof ApiError
      && error.status === 400 && error.code === 'VALIDATION_FAILED' && error.fields.quantity === wires.legacy.errors[0].message)
  })
  await check('기존 http.js는 확장 응답을 허용하지만 ApiError는 번역 메타데이터를 소실', async () => {
    envelope = wires.extended
    await assert.rejects(request('/mock/error/extended'), error => error instanceof ApiError
      && error.messageKey === undefined && error.message === wires.legacy.message)
  })
  await check('검증 어댑터는 기존 오류 타입·추적 ID와 번역 키·보간값을 보존', async () => {
    envelope = wires.extended
    await assert.rejects(compatibleRequest('/mock/error/extended'), error => {
      assert.ok(error instanceof ApiError); assert.equal(error.traceId, 'stage2-local-trace')
      assert.equal(error.fieldErrors[0].code, 'OUT_OF_RANGE')
      assert.deepEqual(error.fieldErrors[0].messageArgs, { min: 1 })
      return true
    })
  })
} finally { globalThis.fetch = originalFetch }
await check('오류 키·보간값을 각 언어로 렌더링하고 동일 코드의 별도 사유를 구분', async () => {
  for (const lang of supported) {
    await i18n.changeLanguage(lang)
    const error = { ...wires.extended, fieldErrors: wires.extended.errors }
    assert.equal(errorText(i18n, error).fields.quantity, i18n.t('validation.minimum', { min: 1 }))
    const maximum = { ...error, fieldErrors: [{ ...error.fieldErrors[0], messageKey: 'validation.maximum', messageArgs: { max: 100 } }] }
    assert.equal(errorText(i18n, maximum).fields.quantity, i18n.t('validation.maximum', { max: 100 }))
  }
})
await check('누락된 오류 리소스와 잘못된 보간값은 기존 서버 메시지 유지', async () => {
  await i18n.changeLanguage('en')
  const missing = { ...wires.missing, fieldErrors: wires.missing.errors }
  assert.equal(errorText(i18n, missing).message, wires.legacy.message)
  assert.equal(errorText(i18n, missing).fields.quantity, wires.legacy.errors[0].message)
  const unsafe = { ...wires.extended, fieldErrors: [{ ...wires.extended.errors[0], messageArgs: { min: '<script>합성</script>', lng: 'ja', accountId: '합성 사용자' } }] }
  assert.equal(errorText(i18n, unsafe).fields.quantity, wires.legacy.errors[0].message)
})
await check('Java·i18next가 동일한 4언어 이메일 템플릿·고정 값을 생성', () => {
  const args = { code: '000141', quantity: '9007199254740993', unit: 'EA', date: '2026-12-22',
    accountId: '9007199254740995', storeId: '9007199254740997', displayName: '합성 점주', signupMethod: 'EMAIL', storeName: '합성 점포' }
  assert.equal(wires.mails.length, 16)
  for (const mail of wires.mails) {
    assert.equal(mail.subject, i18n.t(`mail.${mail.type}.subject`, { ...args, lng: mail.language }))
    assert.equal(mail.body, i18n.t(`mail.${mail.type}.body`, { ...args, lng: mail.language }))
  }
  assert.equal(resolveLanguage({ selected: 'ja' }), 'ja')
  assert.equal(resolveLanguage({ account: { preferredLanguage: 'en' }, selected: 'ja' }), 'en')
})
await check('신규 추천 설명은 저장된 구조와 언어별 템플릿만 사용하고 기존 이력은 불변', () => {
  const before = JSON.stringify(wires)
  for (const lang of supported) {
    const snapshot = wires.newSnapshot
    const text = [...snapshot.parts.map(part => i18n.t(`recommendation.${part}`, { ...snapshot.calculation, lng: lang })),
      ...snapshot.warnings.map(warning => i18n.t(`recommendation.${warning}`, { lng: lang }))].join(' ')
    assert.equal(text, wires.renderedRecommendations[lang])
    assert.ok(!Object.hasOwn(wires.oldHistory, 'parts'))
    assert.equal(wires.oldHistory.originalExplanation, snapshot.originalExplanation)
  }
  assert.equal(JSON.stringify(wires), before)
})
writeFileSync(new URL('./evidence/core-results.json', import.meta.url), JSON.stringify({ node: process.version, cases,
  passed: cases.filter(row => row.passed).length, failed: cases.filter(row => !row.passed).length,
  realAccountApiCalls: 0, geminiCalls: 0, businessSourceModified: false }, null, 2) + '\n')
console.log(JSON.stringify({ stage: 2, corePassed: cases.filter(row => row.passed).length, coreFailed: cases.filter(row => !row.passed).length }))
process.exitCode = cases.every(row => row.passed) ? 0 : 1
