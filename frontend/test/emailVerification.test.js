import assert from 'node:assert/strict'
import test from 'node:test'
import { createEmailVerification } from '../src/auth/emailVerification.js'

const errorResponse = (status, code, message) => Response.json({
  status, code, message, data: null, errors: [], traceId: 'test',
}, { status })

function emailApi(context) {
  const calls = []
  context.mock.method(globalThis, 'fetch', async (path, options) => {
    calls.push({ path, body: JSON.parse(options.body) })
    return Response.json({ data: path.endsWith('/confirm')
      ? { verificationToken: '확인 토큰' } : { verificationId: '확인 번호' } })
  })
  return calls
}

async function confirmed(context) {
  emailApi(context)
  const email = createEmailVerification()
  email.changeEmail('owner@example.com')
  await email.sendCode()
  await email.verifyCode('123456')
  return email
}

test('공통 이메일 확인은 실제 API를 호출하며 이메일 수정 시 확인 증명을 폐기한다', async context => {
  const calls = emailApi(context), email = createEmailVerification()
  email.changeEmail('owner@example.com')
  await email.sendCode()
  assert.equal(email.getSnapshot().step, 'code')
  await email.verifyCode('123456')
  let proof
  await email.submit(value => { proof = value })
  assert.deepEqual(proof, { email: 'owner@example.com', verificationToken: '확인 토큰' })
  assert.deepEqual(calls, [
    { path: '/api/auth/owners/email-verifications', body: { email: 'owner@example.com' } },
    { path: '/api/auth/owners/email-verifications/%ED%99%95%EC%9D%B8%20%EB%B2%88%ED%98%B8/confirm', body: { code: '123456' } },
  ])
  email.changeEmail('other@example.com')
  assert.equal(email.getSnapshot().step, 'email')
  await email.submit(() => assert.fail('수정 후 이전 증명으로 제출'))
  assert.equal(email.getSnapshot().error.code, 'EMAIL_VERIFICATION_INVALID')
})

test('이메일 확인 도중 주소를 수정하면 늦게 온 토큰을 채택하지 않는다', async context => {
  emailApi(context)
  const email = createEmailVerification()
  email.changeEmail('a@example.com')
  await email.sendCode()
  let finish
  context.mock.method(globalThis, 'fetch', () => new Promise(resolve => { finish = resolve }))
  const confirming = email.verifyCode('123456')
  email.changeEmail('b@example.com')
  finish(Response.json({ data: { verificationToken: '이전 주소 증명' } }))
  await confirming
  assert.equal(email.getSnapshot().email, 'b@example.com')
  assert.equal(email.getSnapshot().step, 'email')
})

test('새 이메일 확인 인스턴스에는 주소와 확인 토큰이 남지 않는다', async context => {
  const old = await confirmed(context)
  assert.equal(old.getSnapshot().step, 'details')
  const reloaded = createEmailVerification()
  assert.equal(reloaded.getSnapshot().email, '')
  assert.equal(reloaded.getSnapshot().step, 'email')
})

test('가입 제출 중 중복 호출을 막고 서버가 거절한 증명은 재확인한다', async context => {
  const email = await confirmed(context)
  let finish, calls = 0
  const submitting = email.submit(() => { calls++; return new Promise(resolve => { finish = resolve }) })
  await email.submit(() => { calls++ })
  assert.equal(calls, 1)
  finish()
  await submitting
  await email.submit(async () => { throw { code: 'EMAIL_VERIFICATION_INVALID', message: '재확인 필요' } })
  assert.equal(email.getSnapshot().step, 'email')
})

test('확인 토큰은 10분 뒤 제출에 사용하지 않고 재확인을 요구한다', async context => {
  let now = Date.now()
  context.mock.method(Date, 'now', () => now)
  const email = await confirmed(context)
  now += 10 * 60 * 1000
  await email.submit(() => assert.fail('만료된 증명 제출'))
  assert.equal(email.getSnapshot().error.code, 'EMAIL_VERIFICATION_INVALID')
  assert.equal(email.getSnapshot().step, 'email')
})

test('429와 입력 오류는 재시도 정보와 필드 오류를 유지한다', async context => {
  context.mock.method(globalThis, 'fetch', async () => Response.json({
    code: 'EMAIL_VERIFICATION_COOLDOWN', message: '잠시 후 다시 보내 주세요.',
    errors: [{ field: 'email', message: '이메일 확인' }],
  }, { status: 429, headers: { 'Retry-After': '42' } }))
  const email = createEmailVerification()
  email.changeEmail('a@example.com')
  await email.sendCode()
  assert.equal(email.getSnapshot().error.retryAfter, 42)
  assert.equal(email.getSnapshot().error.fields.email, '이메일 확인')
  assert.equal(email.getSnapshot().pending, false)
})

test('잘못 입력한 코드는 같은 확인 번호로 수정해서 다시 확인할 수 있다', async context => {
  emailApi(context)
  const email = createEmailVerification()
  email.changeEmail('a@example.com')
  await email.sendCode()
  let attempts = 0
  context.mock.method(globalThis, 'fetch', async (_path, options) => {
    assert.ok(_path.endsWith('/email-verifications/%ED%99%95%EC%9D%B8%20%EB%B2%88%ED%98%B8/confirm'))
    if (++attempts === 1) return errorResponse(400, 'EMAIL_VERIFICATION_INVALID', '확인 정보가 유효하지 않습니다.')
    assert.deepEqual(JSON.parse(options.body), { code: '123456' })
    return Response.json({ data: { verificationToken: '확인 토큰' } })
  })
  await email.verifyCode('000000')
  assert.equal(email.getSnapshot().step, 'code')
  await email.verifyCode('123456')
  assert.equal(email.getSnapshot().step, 'details')
})

test('코드 확인 오류 5회 후 이메일을 유지하고 재발송 제한이 끝나면 새 코드로 가입을 이어간다', async context => {
  const email = createEmailVerification()
  let sends = 0
  context.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path.endsWith('/first/confirm')) return errorResponse(400, 'EMAIL_VERIFICATION_INVALID', '확인 실패')
    if (path.endsWith('/second/confirm')) {
      return JSON.parse(options.body).code === '123456'
        ? Response.json({ data: { verificationToken: 'verified' } })
        : errorResponse(400, 'EMAIL_VERIFICATION_INVALID', '확인 실패')
    }
    if (++sends === 2) return Response.json({ code: 'EMAIL_VERIFICATION_COOLDOWN' },
      { status: 429, headers: { 'Retry-After': '15' } })
    return Response.json({ data: { verificationId: sends === 1 ? 'first' : 'second' } })
  })
  email.changeEmail('owner@example.com')
  await email.sendCode()
  for (let i = 0; i < 4; i++) {
    await email.verifyCode('000000')
    assert.equal(email.getSnapshot().step, 'code')
  }
  await email.verifyCode('000000')
  assert.equal(email.getSnapshot().step, 'email')
  assert.equal(email.getSnapshot().email, 'owner@example.com')
  assert.match(email.getSnapshot().error.message, /새.*코드/)
  await email.sendCode()
  assert.equal(email.getSnapshot().error.retryAfter, 15)
  await email.sendCode()
  assert.equal(email.getSnapshot().verificationId, 'second')
  await email.verifyCode('000000')
  assert.equal(email.getSnapshot().step, 'code')
  await email.verifyCode('123456')
  assert.equal(email.getSnapshot().step, 'details')
})
