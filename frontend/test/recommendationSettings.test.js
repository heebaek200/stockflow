import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'
import { applyCafeTemplate, cafeTemplates, canEditOperations, canEditReorder, koreaBusinessDate, reorderBody } from '../src/pages/stores/recommendationSettingsState.js'

test('한국 자정 경계와 이용권별 쓰기 범위를 구분한다', () => {
  assert.equal(koreaBusinessDate(new Date('2026-12-16T14:59:59Z')), '2026-12-16')
  assert.equal(koreaBusinessDate(new Date('2026-12-16T15:00:00Z')), '2026-12-17')
  assert.deepEqual(['NOT_PURCHASED', 'ACTIVE', 'INACTIVE', undefined].map(canEditReorder), [true, true, false, false])
  assert.deepEqual(['NOT_PURCHASED', 'ACTIVE', 'INACTIVE', undefined].map(canEditOperations), [false, true, false, false])
})
test('카페 템플릿은 평균 방식과 품목 일수를 유지하고 납품 기준을 적용한다', () => {
  const fields = applyCafeTemplate({ forecastBasis: 'MONTHLY_AVERAGE', leadTimeDays: '2', shelfLifeDays: '' }, cafeTemplates[2])
  assert.equal(fields.forecastBasis, 'MONTHLY_AVERAGE')
  assert.deepEqual(reorderBody(fields), { forecastBasis: 'MONTHLY_AVERAGE', leadTimeDays: 2, shelfLifeDays: null,
    lookbackDays: 56, coverageDays: 14, safetyStockBasis: 'LEAD_TIME_CONSUMPTION_PERCENT', safetyStockRate: 0.75, minimumOrderQuantity: '1', orderMultiple: '1' })
})

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/' })
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? dom.window : dom.window[name] })
}
Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { userAgent: dom.window.navigator.userAgent, locks: { request: (_name, callback) => callback() } } })
globalThis.BroadcastChannel = class { addEventListener() {} removeEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom' })
const { useSettingsResource } = await vite.ssrLoadModule('/src/pages/stores/useSettingsResource.js')
const { UsageClosurePanel } = await vite.ssrLoadModule('/src/pages/stores/UsageClosurePanel.jsx')
test.after(async () => { await vite.close(); dom.window.close() })

test('조회·저장 지연 응답은 점포 변경 후 폐기하고 저장 실패 시 입력을 유지한다', async () => {
  let oldRead, oldSave, current
  function Editor({ load }) {
    current = useSettingsResource(load)
    return React.createElement('p', null, current.data?.value ?? '')
  }
  const root = createRoot(document.getElementById('root'))
  try {
    await act(async () => root.render(React.createElement(Editor, { key: '1', load: () => new Promise(resolve => { oldRead = resolve }) })))
    await act(async () => root.render(React.createElement(Editor, { key: '2', load: async () => ({ value: '새 점포' }) })))
    await act(async () => oldRead({ value: '이전 점포' }))
    assert.equal(document.querySelector('p').textContent, '새 점포')
    await act(async () => current.change({ value: '편집값' }))
    await act(async () => current.save(async () => { throw { code: 'VALIDATION_FAILED', fields: { value: '오류' } } }))
    assert.equal(current.data.value, '편집값')
    assert.equal(current.error.code, 'VALIDATION_FAILED')
    let saving
    await act(async () => { saving = current.save(() => new Promise(resolve => { oldSave = resolve })) })
    await act(async () => root.render(React.createElement(Editor, { key: '3', load: async () => ({ value: '세 번째 점포' }) })))
    await act(async () => { oldSave({ value: '이전 저장값' }); await saving })
    assert.equal(current.data.value, '세 번째 점포')
    assert.equal(current.saved, false)
  } finally { await act(async () => root.unmount()) }
})
test('설정 조회 범위가 바뀌면 이전 요청을 취소하고 이전 데이터를 노출하지 않는다', async () => {
  let oldRead
  let oldSignal
  let currentRead
  let current
  function Editor({ scopeKey, load }) {
    current = useSettingsResource(load, scopeKey)
    return React.createElement('p', null, current.data?.value ?? current.status)
  }
  const root = createRoot(document.getElementById('root'))
  try {
    await act(async () => root.render(React.createElement(Editor, {
      scopeKey: 'store-a:item-1',
      load: signal => new Promise(resolve => { oldRead = resolve; oldSignal = signal }),
    })))
    await act(async () => root.render(React.createElement(Editor, {
      scopeKey: 'store-b:item-2',
      load: () => new Promise(resolve => { currentRead = resolve }),
    })))
    assert.equal(oldSignal.aborted, true)
    assert.equal(current.status, 'loading')
    assert.equal(current.data, null)
    await act(async () => oldRead({ value: '이전 범위' }))
    assert.equal(current.status, 'loading')
    assert.equal(current.data, null)
    await act(async () => currentRead({ value: '새 범위' }))
    assert.equal(current.data.value, '새 범위')
    assert.equal(document.querySelector('p').textContent, '새 범위')
  } finally { await act(async () => root.unmount()) }
})
test('이전 설정 범위의 저장 응답은 새 범위의 데이터와 완료 상태를 바꾸지 않는다', async () => {
  let finishSave
  let finishCurrentRead
  let current
  function Editor({ scopeKey, load }) {
    current = useSettingsResource(load, scopeKey)
    return React.createElement('p', null, current.data?.value ?? current.status)
  }
  const root = createRoot(document.getElementById('root'))
  try {
    await act(async () => root.render(React.createElement(Editor, {
      scopeKey: 'store-a', load: async () => ({ value: 'A' }),
    })))
    let saving
    await act(async () => { saving = current.save(() => new Promise(resolve => { finishSave = resolve })) })
    await act(async () => root.render(React.createElement(Editor, {
      scopeKey: 'store-b', load: () => new Promise(resolve => { finishCurrentRead = resolve }),
    })))
    assert.equal(current.status, 'loading')
    assert.equal(current.data, null)
    assert.equal(current.pending, false)
    assert.equal(current.saved, false)
    await act(async () => { finishSave({ value: 'A 저장 응답' }); await saving })
    assert.equal(current.status, 'loading')
    assert.equal(current.data, null)
    assert.equal(current.pending, false)
    assert.equal(current.saved, false)
    await act(async () => finishCurrentRead({ value: 'B' }))
    assert.equal(current.data.value, 'B')
  } finally { await act(async () => root.unmount()) }
})
test('Strict Mode effect 재실행은 첫 조회를 취소하고 두 번째 조회 결과를 표시한다', async () => {
  const attempts = []
  let current
  function Editor() {
    current = useSettingsResource(signal => new Promise(resolve => attempts.push({ signal, resolve })), 'strict-scope')
    return React.createElement('p', null, current.data?.value ?? current.status)
  }
  const root = createRoot(document.getElementById('root'))
  try {
    await act(async () => root.render(React.createElement(React.StrictMode, null, React.createElement(Editor))))
    assert.ok(attempts.length >= 2)
    assert.equal(attempts[0].signal.aborted, true)
    await act(async () => attempts[0].resolve({ value: '첫 조회의 늦은 응답' }))
    assert.equal(current.status, 'loading')
    assert.equal(current.data, null)
    await act(async () => attempts.at(-1).resolve({ value: 'Strict Mode 최신 결과' }))
    assert.equal(current.data.value, 'Strict Mode 최신 결과')
    assert.equal(current.status, 'success')
  } finally { await act(async () => root.unmount()) }
})
test('점원에게 마감 컴포넌트와 API 호출을 제공하지 않는다', async () => {
  const root = createRoot(document.getElementById('root'))
  const original = globalThis.fetch
  globalThis.fetch = () => { throw new Error('점원 마감 요청 금지') }
  try {
    await act(async () => root.render(React.createElement(UsageClosurePanel, { account: { role: 'STAFF' }, storeId: '1' })))
    assert.equal(document.getElementById('root').textContent, '')
  } finally { globalThis.fetch = original; await act(async () => root.unmount()) }
})

test('설정 조회 취소는 공유 토큰 갱신을 중단하지 않고 다른 조회를 완료한다', async context => {
  const { signIn } = await vite.ssrLoadModule('/src/auth/session.js')
  const { getReorderSettings, getSeasons, getUsageClosure } = await vite.ssrLoadModule('/src/api/recommendationSettingsApi.js')
  const sid = crypto.randomUUID()
  const makeToken = version => `test.${Buffer.from(JSON.stringify({ sid, version })).toString('base64url')}.test`
  const firstToken = makeToken(1)
  const renewedToken = makeToken(2)
  let refreshStarted
  const refreshIsStarted = new Promise(resolve => { refreshStarted = resolve })
  let finishRefresh
  const refreshResponse = new Promise(resolve => { finishRefresh = resolve })
  let refreshCalls = 0
  const settingsSignals = []

  // 실제 브라우저 LockManager처럼 인증 갱신 임계 구역을 직렬화한다.
  const previousLocks = navigator.locks
  let lockTail = Promise.resolve()
  navigator.locks = { request: async (_name, callback) => {
    const previous = lockTail
    let release
    lockTail = new Promise(resolve => { release = resolve })
    await previous
    try { return await callback() } finally { release() }
  } }
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/owners/login') return Response.json({ data: { accessToken: firstToken, expiresIn: 900 } })
    if (url === '/api/auth/me') return Response.json({ data: { accountId: 1, role: 'OWNER' } })
    if (url === '/api/auth/refresh') {
      refreshCalls++
      refreshStarted()
      return refreshResponse
    }
    if (url.startsWith('/api/stores/21/')) {
      settingsSignals.push(options.signal)
      if (options.headers.Authorization === `Bearer ${firstToken}`) {
        return Response.json({ code: 'UNAUTHENTICATED', message: '인증 만료', errors: [] }, { status: 401 })
      }
      return Response.json({ data: url.endsWith('/settings/seasons') ? { seasons: [] } : { closed: false } })
    }
    throw new Error(`Unexpected request: ${url}`)
  })

  try {
    await signIn('owner', {})
    const cancelledController = new AbortController()
    const activeController = new AbortController()
    const cancelledRead = getSeasons('21', { signal: cancelledController.signal }).then(
      () => null, error => error,
    )
    const activeRead = getUsageClosure('21', '2026-12-21', { signal: activeController.signal })
    await refreshIsStarted
    cancelledController.abort()
    finishRefresh(Response.json({ data: { accessToken: renewedToken, expiresIn: 900 } }))

    const cancelledError = await cancelledRead
    assert.equal(cancelledError.code, 'REQUEST_ABORTED')
    assert.deepEqual(await activeRead, { closed: false })
    assert.equal(refreshCalls, 1)
    assert.ok(settingsSignals.includes(cancelledController.signal))
    assert.ok(settingsSignals.includes(activeController.signal))

    const reorderController = new AbortController()
    await getReorderSettings('21', '9', { signal: reorderController.signal })
    assert.ok(settingsSignals.includes(reorderController.signal))
  } finally {
    navigator.locks = previousLocks
  }
})
