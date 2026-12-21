import assert from 'node:assert/strict'
import test from 'node:test'
import { createLatestRequest } from '../src/async/createLatestRequest.js'

test('조회 상태는 초기, 진행 중, 성공, 빈 결과를 구분한다', async () => {
  const request = createLatestRequest(async value => value, { isEmpty: value => value.length === 0 })
  assert.deepEqual(request.getSnapshot(), { status: 'idle', pending: false, refreshing: false, data: null, error: null })

  const loading = request.load(['결과'])
  assert.equal(request.getSnapshot().status, 'loading')
  assert.equal(request.getSnapshot().pending, true)
  await loading
  assert.deepEqual(request.getSnapshot(), { status: 'success', pending: false, refreshing: false, data: ['결과'], error: null })

  await request.load([])
  assert.deepEqual(request.getSnapshot(), { status: 'empty', pending: false, refreshing: false, data: [], error: null })
})

test('조회 실패와 취소는 서로 다른 상태이며 취소는 오류를 만들지 않는다', async () => {
  const request = createLatestRequest(async (_value, signal) => {
    if (_value === 'fail') throw new Error('네트워크 오류')
    return new Promise(resolve => signal.addEventListener('abort', resolve, { once: true }))
  })

  await request.load('fail')
  assert.equal(request.getSnapshot().status, 'error')
  assert.equal(request.getSnapshot().error.message, '네트워크 오류')

  const pending = request.load('cancel')
  request.cancel()
  await pending
  assert.deepEqual(request.getSnapshot(), { status: 'cancelled', pending: false, refreshing: false, data: null, error: null })
})

test('이전 조회의 늦은 성공과 실패는 최신 조회 상태를 덮어쓰지 않는다', async () => {
  const pending = []
  const request = createLatestRequest(value => new Promise((resolve, reject) => pending.push({ value, resolve, reject })))
  const previous = request.load('이전')
  const current = request.load('현재')

  pending[1].resolve({ value: '현재 결과' })
  await current
  pending[0].reject(new Error('늦은 이전 요청 오류'))
  await previous

  assert.deepEqual(request.getSnapshot(), {
    status: 'success', pending: false, refreshing: false, data: { value: '현재 결과' }, error: null,
  })
})

test('이전 요청의 늦은 실패는 새 요청이 진행 중인 상태를 바꾸지 않는다', async () => {
  const pending = []
  const request = createLatestRequest(value => new Promise((resolve, reject) => pending.push({ value, resolve, reject })))
  const previous = request.load('이전')
  const current = request.load('현재')
  pending[0].reject(new Error('늦은 이전 요청 오류'))
  await previous
  assert.equal(request.getSnapshot().status, 'loading')
  assert.equal(request.getSnapshot().pending, true)
  assert.equal(request.getSnapshot().error, null)
  pending[1].resolve('현재 결과')
  await current
  assert.equal(request.getSnapshot().data, '현재 결과')
  assert.equal(request.getSnapshot().status, 'success')
})

test('명시적으로 반영한 데이터가 진행 중인 조회의 늦은 응답에 덮이지 않는다', async () => {
  let resolve
  const request = createLatestRequest(() => new Promise(done => { resolve = done }))
  const loading = request.load()
  request.setData({ value: '저장 후 최신값' })
  resolve({ value: '저장 전 조회값' })
  await loading
  assert.deepEqual(request.getSnapshot(), {
    status: 'success', pending: false, refreshing: false, data: { value: '저장 후 최신값' }, error: null,
  })
})

test('같은 범위 재조회는 이전 데이터를 유지하고 빈 결과·실패와 구분한다', async () => {
  let resolve
  let fail = false
  const request = createLatestRequest(async () => {
    if (fail) throw new Error('갱신 실패')
    return new Promise(done => { resolve = done })
  }, {
    keepPreviousDataOnRefresh: true,
    initialStatus: 'loading',
    isEmpty: data => Array.isArray(data) && data.length === 0,
  })

  const initial = request.load()
  resolve(['기존 데이터'])
  await initial
  const refresh = request.load()
  assert.deepEqual(request.getSnapshot(), {
    status: 'loading', pending: false, refreshing: true, data: ['기존 데이터'], error: null,
  })
  resolve([])
  await refresh
  assert.equal(request.getSnapshot().status, 'empty')
  assert.deepEqual(request.getSnapshot().data, [])

  fail = true
  await request.load()
  assert.equal(request.getSnapshot().status, 'error')
  assert.equal(request.getSnapshot().error.message, '갱신 실패')
})
