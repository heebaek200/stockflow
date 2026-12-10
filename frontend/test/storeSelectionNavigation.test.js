import assert from 'node:assert/strict'
import test from 'node:test'
import { resolveStoreSelectionPath } from '../src/pages/stores/storeSelectionNavigation.js'

const completeChecklist = [
  'STORE_REGISTRATION', 'ITEM_SETUP', 'INITIAL_STOCK', 'REORDER_SETTINGS', 'ALERT_SETTINGS',
].map(stepCode => ({ stepCode, completedAt: '2026-12-10T12:00:00+09:00' }))

test('loads the selected store checklist and routes completed stores to dashboard', async () => {
  const requested = []
  const path = await resolveStoreSelectionPath('7', async storeId => {
    requested.push(storeId)
    return { storeId: Number(storeId), steps: completeChecklist }
  })

  assert.deepEqual(requested, ['7'])
  assert.equal(path, '/stores/7/dashboard')
})

test('routes stores with any incomplete server checklist step to onboarding', async () => {
  const steps = completeChecklist.map(step => ({ ...step }))
  steps[2].completedAt = null
  const path = await resolveStoreSelectionPath('7', async () => ({ storeId: 7, steps }))

  assert.equal(path, '/stores/7/onboarding')
})

test('does not navigate when checklist retrieval fails', async () => {
  await assert.rejects(
    resolveStoreSelectionPath('7', async () => { throw new Error('checklist unavailable') }),
    /checklist unavailable/,
  )
})
