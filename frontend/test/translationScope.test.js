import assert from 'node:assert/strict'
import test from 'node:test'
import { createTranslationScope } from '../src/i18n/translationScope.js'

const target = (id = '9007199254740993', field = 'title', version = '1') => ({ resourceType: 'OWNER_POST', resourceId: id, sourceVersion: version, fields: [field] })
const item = (target, language = 'en', status = 'COMPLETED', extra = {}) => ({ resourceType: target.resourceType, resourceId: target.resourceId,
  sourceVersion: target.sourceVersion, field: target.fields[0], targetLanguage: language, translationId: '9007199254740995', status,
  ...(status === 'COMPLETED' ? { translatedText: 'Translated text' } : {}), ...extra })
const tick = () => new Promise(resolve => setImmediate(resolve))
const deferred = () => { let resolve, reject; const promise = new Promise((yes, no) => { resolve = yes; reject = no }); return { promise, resolve, reject } }

test('목록 20건을 한 요청으로 묶고 중복·완료 재사용은 추가 요청하지 않는다', async () => {
  const calls = []
  const scope = createTranslationScope({ language: 'en', request: async (language, targets) => { calls.push(targets); return { items: targets.map(value => item(value)) } } })
  const targets = Array.from({ length: 20 }, (_, index) => target(String(9000 + index)))
  targets.forEach(value => { scope.ensure(value); scope.ensure(value) })
  await tick(); assert.equal(calls.length, 1); assert.equal(calls[0].length, 20)
  targets.forEach(value => { assert.equal(scope.get(scope.keyOf(value)).status, 'COMPLETED'); scope.ensure(value, true) })
  await tick(); assert.equal(calls.length, 1)
  assert.deepEqual(Object.keys(calls[0][0]).sort(), ['resourceType', 'resourceId', 'sourceVersion', 'fields'].sort())
  scope.dispose()
})
test('자동 확인 설정이 없으면 원문 대기 상태를 유지하고 수동 GET만 수행한다', async () => {
  let reads = 0
  const value = target(), scope = createTranslationScope({ language: 'en', request: async () => ({ items: [item(value, 'en', 'PENDING')] }),
    read: async () => { reads++; return item(value) } })
  const key = scope.ensure(value); await tick(); assert.equal(reads, 0); assert.equal(scope.get(key).status, 'PENDING')
  await scope.check(key); assert.equal(reads, 1); assert.equal(scope.get(key).status, 'COMPLETED')
  await scope.check(key); assert.equal(reads, 1); scope.dispose()
})
test('대역용 설정의 자동 확인 횟수는 유한하며 한도·승인 실패는 완료로 표시하지 않는다', async t => {
  t.mock.timers.enable({ apis: ['setTimeout'] })
  let reads = 0
  const value = target(), scope = createTranslationScope({ language: 'en', interval: 10, maxPolls: 2,
    request: async () => ({ items: [item(value, 'en', 'PENDING')] }), read: async () => { reads++; return item(value, 'en', 'PROCESSING') } })
  scope.ensure(value); await tick()
  for (let i = 0; i < 5; i++) { t.mock.timers.tick(10); await tick() }
  assert.equal(reads, 2); scope.dispose()
  for (const reasonCode of ['QUOTA_LIMITED', 'TRANSMISSION_NOT_APPROVED', 'PROVIDER_UNAVAILABLE']) {
    const failed = createTranslationScope({ language: 'en', request: async () => ({ items: [item(value, 'en', 'UNAVAILABLE', { reasonCode })] }) })
    const key = failed.ensure(value); await tick(); assert.equal(failed.get(key).reasonCode, reasonCode); assert.notEqual(failed.get(key).status, 'COMPLETED'); failed.dispose()
  }
})
test('계정·점포·언어 세대 폐기는 완료 캐시와 취소를 무시한 지연 응답도 버린다', async () => {
  const result = deferred(), value = target()
  let signal
  const old = createTranslationScope({ language: 'en', request: (_language, _targets, options) => { signal = options.signal; return result.promise } })
  const key = old.ensure(value); await tick(); old.dispose(); assert.ok(signal.aborted)
  const current = createTranslationScope({ language: 'ja', request: async () => ({ items: [item(value, 'ja')] }) })
  result.resolve({ items: [item(value)] }); await tick(); assert.equal(old.get(key), undefined); assert.equal(current.get(key), undefined)
  current.ensure(value); await tick(); assert.equal(current.get(key).targetLanguage, 'ja'); current.dispose()
})
test('원문 버전·언어·식별자 불일치와 누락·중복 결과는 번역으로 채택하지 않는다', async () => {
  const value = target()
  for (const response of [[item(value, 'ja')], [item(value, 'en', 'COMPLETED', { sourceVersion: '2' })], [], [item(value), item(value)]]) {
    const scope = createTranslationScope({ language: 'en', request: async () => ({ items: response }) })
    const key = scope.ensure(value); await tick(); assert.equal(scope.get(key).reasonCode, 'INVALID_RESPONSE'); scope.dispose()
  }
})
test('이전 GET 응답은 완료된 새 결과를 덮어쓰지 못하며 버전 변경은 새 키로 요청한다', async () => {
  const first = deferred(), second = deferred(), value = target(); let reads = 0, requests = 0
  const scope = createTranslationScope({ language: 'en', request: async (_language, targets) => { requests++; return { items: targets.map(value => item(value, 'en', 'PENDING')) } },
    read: () => (++reads === 1 ? first.promise : second.promise) })
  const key = scope.ensure(value); await tick(); const old = scope.check(key), current = scope.check(key)
  second.resolve(item(value)); await current; first.resolve(item(value, 'en', 'PROCESSING')); await old
  assert.equal(scope.get(key).status, 'COMPLETED')
  const changed = target(value.resourceId, 'title', '2'); scope.ensure(changed); await tick(); assert.equal(requests, 2); assert.notEqual(scope.keyOf(changed), key); scope.dispose()
})
test('권한 오류는 완료된 번역도 숨기고 게시글 삭제는 하위 댓글까지 숨긴다', async () => {
  for (const status of [403, 404]) {
    const post = target(), body = target(post.resourceId, 'content')
    const child = { resourceType: 'OWNER_COMMENT', resourceId: '99', postId: post.resourceId, sourceVersion: '1', fields: ['content'] }
    const scope = createTranslationScope({ language: 'en', request: async (_language, values) => ({ items: values.map(value => item(value, 'en', value.fields[0] === 'title' ? 'PENDING' : 'COMPLETED')) }),
      read: async () => { throw { status } } })
    const key = scope.ensure(post); scope.ensure(body); scope.ensure(child); await tick(); await scope.check(key)
    assert.ok(scope.get(scope.keyOf(body)).denied); assert.ok(scope.get(scope.keyOf(child)).denied)
    if (status === 403) {
      const newlyVisible = target('100')
      const next = scope.ensure(newlyVisible)
      assert.ok(scope.get(next).denied); assert.ok(scope.isDenied())
    }
    scope.dispose()
  }
})
test('같은 품목의 원문 버전 조회는 세대 안에서 재사용하고 세대 폐기 뒤에는 채택하지 않는다', async () => {
  let calls = 0; const result = deferred()
  const scope = createTranslationScope({ language: 'en', lookupItem: () => { calls++; return result.promise } })
  const one = scope.itemSource('9007199254740993'), two = scope.itemSource('9007199254740993')
  assert.equal(calls, 1); scope.dispose(); result.resolve({ translationSourceVersion: '1', name: '원문' })
  assert.equal(await one, null); assert.equal(await two, null)
})
