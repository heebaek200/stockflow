import assert from 'node:assert/strict'
import test from 'node:test'
import { readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import i18n, { anonymousLanguage, languages, t } from '../src/i18n/index.js'
import { catalog, fixed, localizeUi } from '../src/i18n/catalog.js'
import { ApiError } from '../src/api/ApiError.js'
import { validateItemForm } from '../src/pages/items/itemForm.js'
import { localizedDateTimeFormat, localizedNumberFormat } from '../src/i18n/format.js'
import { koreaBusinessDate } from '../src/pages/stores/recommendationSettingsState.js'

const resources = Object.fromEntries(languages.map(language => [language, JSON.parse(readFileSync(new URL(`../src/i18n/locales/${language}.json`, import.meta.url)))]))
const variables = value => [...value.matchAll(/{{\s*(\w+)\s*}}/g)].map(match => match[1]).sort()
test('4개 언어의 전체 키·보간 변수와 의미 키 형식이 일치한다', () => {
  const keys = Object.keys(resources.ko).sort()
  assert.ok(keys.length > 1000)
  for (const language of languages) {
    assert.deepEqual(Object.keys(resources[language]).sort(), keys)
    for (const key of keys) {
      assert.match(key, /^[a-z][A-Za-z0-9]*(\.[a-z][A-Za-z0-9]*)+$/)
      assert.equal(typeof resources[language][key], 'string')
      assert.ok(resources[language][key].trim(), key)
      assert.deepEqual(variables(resources[language][key]), variables(resources.ko[key]), language + ':' + key)
    }
  }
})
test('익명 언어는 명시 선택·브라우저·한국어 순서이며 저장소 차단도 브라우저 언어로 대체한다', () => {
  assert.equal(anonymousLanguage({ getItem: () => 'ja' }, ['en-US']), 'ja')
  assert.equal(anonymousLanguage({ getItem: () => 'unsupported' }, ['fr', 'zh-Hans-CN']), 'zh-CN')
  assert.equal(anonymousLanguage({ getItem() { throw Error('blocked') } }, ['en-GB']), 'en')
  assert.equal(anonymousLanguage({ getItem: () => null }, ['zh-TW', 'fr']), 'ko')
})
test('고정 상수의 자료형·참조는 유지하며 언어별 문구와 누락 한국어 대체를 적용한다', async () => {
  const labels = catalog({ nested: [fixed('language.choose')] })
  const original = labels.nested
  for (const language of languages) {
    await i18n.changeLanguage(language)
    assert.equal(labels.nested, original)
    assert.equal(labels.nested[0], resources[language]['language.choose'])
  }
  await i18n.changeLanguage('en')
  i18n.addResource('ko', 'translation', 'test.fallback', '한국어 대체')
  assert.equal(t('test.fallback'), '한국어 대체')
  assert.equal(localizeUi(resources.ko['language.choose']), resources.en['language.choose'])
  await i18n.changeLanguage('ko')
})
test('오류는 알려진 서버 키만 번역하고 상태·코드·필드·미등록 원문·민감 입력은 보존한다', async () => {
  const error = new ApiError(400, { code: 'INVALID_REQUEST', message: '기존 오류', messageKey: 'error.request.invalid',
    errors: [{ field: 'title', code: 'INVALID_VALUE', message: '기존 필드', messageKey: 'validation.checkInput' }], traceId: 'unchanged' })
  const unknown = new ApiError(409, { code: 'CONFLICT', message: '<script>unknown</script>', messageKey: 'unknown.key', messageArgs: { secret: 'never-interpolated' } })
  for (const language of languages) {
    await i18n.changeLanguage(language)
    assert.equal(error.message, resources[language]['error.request.invalid'])
    assert.equal(error.fields.title, resources[language]['validation.checkInput'])
    assert.equal(error.status, 400); assert.equal(error.code, 'INVALID_REQUEST'); assert.equal(error.traceId, 'unchanged')
    assert.equal(unknown.message, '<script>unknown</script>')
  }
  await i18n.changeLanguage('ko')
})
test('클라이언트 검증 오류도 입력값을 바꾸지 않고 현재 언어로 전환한다', async () => {
  const values = { name: '', itemKind: '', baseUnit: '', defaultSaleUnitPrice: '', shortageThreshold: '', overstockThreshold: '' }
  let error
  try { validateItemForm(values) } catch (failure) { error = failure }
  assert.ok(error?.fields.name)
  const field = error.errors.find(value => value.field === 'name')
  for (const language of languages) { await i18n.changeLanguage(language); assert.equal(error.fields.name, t(field.messageKey)) }
  assert.equal(values.name, ''); assert.equal(values.defaultSaleUnitPrice, '')
  await i18n.changeLanguage('ko')
})
test('표시 언어가 바뀌어도 한국 업무일·시간대와 64비트 정밀도를 유지한다', async () => {
  const instant = new Date('2026-12-31T16:00:00Z')
  const clock = localizedDateTimeFormat({ timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit', day: '2-digit' })
  const number = localizedNumberFormat()
  for (const language of languages) {
    await i18n.changeLanguage(language)
    assert.equal(koreaBusinessDate(instant), '2027-01-01')
    const parts = Object.fromEntries(clock.formatToParts(instant).map(part => [part.type, part.value]))
    assert.equal(parts.year, '2027'); assert.equal(parts.month, '01'); assert.equal(parts.day, '01')
    assert.equal(number.format(9223372036854775807n).replace(/\D/g, ''), '9223372036854775807')
  }
  await i18n.changeLanguage('ko')
})
test('번역 리소스가 모든 업무 소스의 고정 한국어 문구를 대체하며 원문 HTML 삽입 경로를 추가하지 않는다', () => {
  function scan(directory) {
    for (const entry of readdirSync(directory, { withFileTypes: true })) {
      const filename = join(directory, entry.name)
      if (entry.isDirectory() && entry.name !== 'i18n') scan(filename)
      else if (/\.(js|jsx)$/.test(filename)) {
        const source = readFileSync(filename, 'utf8').replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '')
        assert.doesNotMatch(source, /['"`]([^'"`\r\n]*[가-힣][^'"`\r\n]*)['"`]/, filename)
        for (const match of source.matchAll(/\b(?:t|fixed)\(['"]([^'"]+)['"]/g)) assert.ok(Object.hasOwn(resources.ko, match[1]), `${filename}: ${match[1]}`)
      }
    }
  }
  scan(fileURLToPath(new URL('../src', import.meta.url)))
  assert.doesNotMatch(readFileSync(new URL('../src/i18n/TranslatedText.jsx', import.meta.url), 'utf8'), /dangerouslySetInnerHTML|innerHTML\s*=/)
})
