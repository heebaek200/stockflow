import assert from 'node:assert/strict'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { networkInterfaces } from 'node:os'
import { createConnection } from 'node:net'
import { createGate, createAudit, fingerprint, mockTransport, startBoundary, startMock, containsRestrictedText } from './boundary.mjs'
import { canaries, leakCount } from './canaries.mjs'

const dataset = JSON.parse(readFileSync(new URL('./fixtures/dataset.json', import.meta.url)))
const manifest = JSON.parse(readFileSync(new URL('./fixtures/approved-manifest.json', import.meta.url)))
const cases = []
let auditText = ''
const audit = createAudit(line => { auditText += line })
let mock, boundary
const check = async (name, action) => {
  const before = mock?.received.length ?? 0
  try { await action(); cases.push({ name, passed: true, mockHttpCalls: (mock?.received.length ?? 0) - before }) }
  catch (error) { cases.push({ name, passed: false,
    mockHttpCalls: (mock?.received.length ?? 0) - before,
    failureKind: ['TypeError', 'AssertionError', 'Error'].includes(error?.name) ? error.name : 'OTHER' }) }
}
const input = (resourceId = 'owner-post-a', fields = ['title', 'content'], language = 'en') => ({ resourceId, fields, language })
const post = async (body, options = {}) => {
  const response = await fetch(`${boundary.origin}${options.path ?? '/translations'}`, {
    method: 'POST', headers: { 'content-type': 'application/json', authorization: canaries.auth,
      cookie: canaries.cookie, 'x-api-key': canaries.apiKey, 'x-request-id': canaries.requestId },
    body: options.raw ?? JSON.stringify(body),
  })
  return { status: response.status, body: await response.json() }
}
const blocked = async (body, code, options) => {
  const count = mock.received.length
  const response = await post(body, options)
  assert.equal(response.status, 400)
  assert.equal(response.body.code, code)
  assert.equal(mock.received.length, count)
}

try {
  mock = await startMock()
  boundary = await startBoundary(createGate(dataset, manifest, audit), mockTransport(mock.origin), audit)
  await check('격리 컨테이너에는 루프백 인터페이스만 존재', () => {
    assert.ok(Object.values(networkInterfaces()).flat().every(address => address.internal))
  })
  await check('실제 키 환경변수·업무 설정·업무 소스를 주입하지 않음', () => {
    for (const key of ['GEMINI_API_KEY', 'GOOGLE_API_KEY', 'OPENAI_API_KEY', 'JWT_SIGNING_KEY_BASE64', 'DB_URL', 'REDIS_URL']) {
      assert.equal(process.env[key], undefined)
    }
    assert.equal(existsSync('/validation/.env'), false)
    assert.equal(existsSync('/validation/src/main'), false)
  })
  await check('비루프백 네트워크 접근 차단', async () => {
    const blocked = await new Promise(resolve => {
      // 문서용 예약 IP만 사용한다. 실제 공급자·DNS에는 접근하지 않는다.
      const socket = createConnection({ host: '192.0.2.1', port: 443 })
      socket.on('connect', () => { socket.destroy(); resolve(false) })
      socket.on('error', error => resolve(['ENETUNREACH', 'EHOSTUNREACH', 'EACCES'].includes(error.code)))
      socket.setTimeout(500, () => { socket.destroy(); resolve(false) })
    })
    assert.equal(blocked, true)
  })
  await check('승인된 게시글·댓글·품목 8개만 필드 단위 전송', async () => {
    for (const approval of manifest.approvals) {
      const result = await post(input(approval.id, approval.fields))
      assert.equal(result.status, 200)
      const record = dataset.records.find(record => record.id === approval.id)
      assert.deepEqual(mock.received.at(-1).body, { language: 'en', items: approval.fields.map(field => ({ field, text: record.fields[field] })) })
    }
    assert.equal(mock.received.length, 8)
  })
  await check('요청의 원문·승인·합성 출처 주장으로 우회 불가', async () => {
    for (const [key, value] of Object.entries({ text: canaries.source, content: canaries.source,
      synthetic: true, isSynthetic: true, approved: true, origin: 'SYNTHETIC', datasetId: dataset.datasetId,
      fingerprint: manifest.approvals[0].fingerprint, manifest, apiKey: canaries.apiKey,
      providerUrl: 'https://generativelanguage.googleapis.com' })) {
      await blocked({ ...input(), [key]: value }, 'INVALID_REQUEST')
    }
  })
  await check('미승인 합성·사용자 출처 대역·알 수 없는 ID 전송 차단', async () => {
    for (const id of ['unapproved-synthetic', 'user-input-stub', 'unknown']) await blocked(input(id), 'SOURCE_DENIED')
    await blocked({ ...input('user-input-stub'), isSynthetic: true, approved: true }, 'INVALID_REQUEST')
  })
  await check('거래처명·연락처·메모 전체 제외', async () => {
    for (const field of ['name', 'contact', 'memo']) await blocked(input('supplier-stub', [field]), 'FIELD_DENIED')
  })
  await check('추천 설명·사용자명·점포명 전송 제외', async () => {
    await blocked(input('recommendation-stub', ['aiExplanation']), 'FIELD_DENIED')
    for (const field of ['displayName', 'storeName']) await blocked(input('identity-stub', [field]), 'FIELD_DENIED')
  })
  await check('허용 자료에서도 미허용·중복·혼합 필드 전체 거절', async () => {
    for (const fields of [['title', 'contact'], ['title', 'title'], ['__proto__'], ['toString'], ['author'], ['category'], []]) {
      await blocked(input('owner-post-a', fields), fields.length && fields.length === new Set(fields).size ? 'FIELD_DENIED' : 'INVALID_REQUEST')
    }
  })
  await check('승인 뒤 원문 파일 변경 시 승인 지문 불일치 차단', () => {
    const changed = structuredClone(dataset)
    changed.records[0].fields.content = canaries.source
    assert.throws(() => createGate(changed, manifest, audit)(input()), { code: 'SOURCE_DENIED' })
  })
  await check('승인 출처와 범위가 틀린 목록은 거절', () => {
    for (const patch of [{ scope: 'GEMINI_ALLOWED' }, { datasetId: 'other' }, { policyComment: 'client-claim' }]) {
      assert.throws(() => createGate(dataset, { ...manifest, ...patch }, audit)(input()), { code: 'SOURCE_DENIED' })
    }
  })
  await check('잘못 승인된 합성 자료의 연락처·인증 표식도 추가 차단', () => {
    for (const value of [canaries.contact, canaries.email, canaries.auth, canaries.apiKey]) {
      const changed = structuredClone(dataset)
      changed.records[0].fields.content = value
      const approvals = structuredClone(manifest)
      approvals.approvals[0].fingerprint = fingerprint(changed.records[0])
      assert.throws(() => createGate(changed, approvals, audit)(input()), { code: 'CONTENT_DENIED' })
      assert.equal(containsRestrictedText(value), true)
    }
  })
  await check('민감 헤더를 모의 공급자에게 전달하지 않음', () => {
    for (const request of mock.received) {
      assert.equal(request.headers.authorization, undefined)
      assert.equal(request.headers.cookie, undefined)
      assert.equal(request.headers['x-api-key'], undefined)
      assert.equal(request.headers['x-request-id'], undefined)
      assert.deepEqual(Object.keys(request.body).sort(), ['items', 'language'])
    }
  })
  await check('실제 공급자·임의 URL·자격 증명 URL 설정 차단', () => {
    for (const origin of ['https://generativelanguage.googleapis.com', 'http://localhost:80',
      'http://127.0.0.1:80@192.0.2.1', `${mock.origin}/path`, 'file:///tmp/data']) {
      assert.throws(() => mockTransport(origin), /LOCAL_MOCK_ONLY/)
    }
  })
  await check('잘못된 JSON·민감 쿼리·초과 본문을 로그 없이 거절', async () => {
    await blocked(null, 'INVALID_REQUEST', { raw: '{' + canaries.personal })
    await blocked(input(), 'INVALID_REQUEST', { path: `/translations?apiKey=${canaries.apiKey}` })
    await blocked(null, 'INVALID_REQUEST', { raw: canaries.source.repeat(400) })
  })
  await check('공급자 오류 원문·가짜 키를 로그와 오류 응답에 반사하지 않음', async () => {
    const fault = Object.values(canaries).join(' ')
    mock.setFault(fault)
    const result = await post(input())
    assert.equal(result.status, 503)
    assert.deepEqual(result.body, { code: 'PROVIDER_FAILED' })
    mock.setFault(null)
  })
  await check('로그 검사기의 양성 대조군은 모든 비노출 표식을 검출', () => {
    for (const value of Object.values(canaries)) assert.ok(leakCount(value, dataset) > 0)
    for (const record of dataset.records) for (const value of Object.values(record.fields)) assert.ok(leakCount(value, dataset) > 0)
  })
  await check('감사 로그는 허용 메타데이터뿐이며 원문·번역문·기밀 표식 없음', () => {
    assert.equal(leakCount(auditText, dataset), 0)
    for (const line of auditText.trim().split('\n')) assert.deepEqual(Object.keys(JSON.parse(line)).sort(), ['event', 'outcome', 'sequence'])
  })
} catch { cases.push({ name: '검증 환경 준비', passed: false }) }
finally {
  await boundary?.close()
  await mock?.close()
}
writeFileSync('/evidence/audit.ndjson', auditText)
writeFileSync('/evidence/results.json', JSON.stringify({ stage: 1, cases,
  passed: cases.filter(value => value.passed).length, failed: cases.filter(value => !value.passed).length,
  approvedRecords: manifest.approvals.length, mockHttpCalls: mock?.received.length ?? 0,
  realProviderCalls: 0, paidApiCalls: 0, auditLeakCount: leakCount(auditText, dataset) }, null, 2) + '\n')
console.log(JSON.stringify({ event: 'STAGE1_COMPLETE', passed: cases.filter(value => value.passed).length,
  failed: cases.filter(value => !value.passed).length }))
process.exitCode = cases.every(value => value.passed) ? 0 : 1
