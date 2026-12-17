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
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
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
test('점원에게 마감 컴포넌트와 API 호출을 제공하지 않는다', async () => {
  const root = createRoot(document.getElementById('root'))
  const original = globalThis.fetch
  globalThis.fetch = () => { throw new Error('점원 마감 요청 금지') }
  try {
    await act(async () => root.render(React.createElement(UsageClosurePanel, { account: { role: 'STAFF' }, storeId: '1' })))
    assert.equal(document.getElementById('root').textContent, '')
  } finally { globalThis.fetch = original; await act(async () => root.unmount()) }
})
