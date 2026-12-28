import assert from 'node:assert/strict'
import test from 'node:test'
import { openStoreSelection, resolveStoreSelectionPath } from '../src/pages/stores/storeSelectionNavigation.js'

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

test('an owner who completed setup at another store opens the selected dashboard directly', async () => {
  const events = []
  const path = await openStoreSelection('8', 'owner-3', {
    onboardingComplete: true,
    loadChecklist: async () => assert.fail('account completion already covers this store'),
    markSelected: (accountId, storeId) => events.push(`select:${accountId}:${storeId}`),
    navigate: nextPath => events.push(`navigate:${nextPath}`),
  })

  assert.equal(path, '/stores/8/dashboard')
  assert.deepEqual(events, ['select:owner-3:8', 'navigate:/stores/8/dashboard'])
})

test('the completed-store entry checks its checklist before recording selection and navigating', async () => {
  const events = []
  const path = await openStoreSelection('7', 'owner-3', {
    loadChecklist: async storeId => {
      events.push(`check:${storeId}`)
      return { storeId: Number(storeId), steps: completeChecklist }
    },
    markSelected: (accountId, storeId) => events.push(`select:${accountId}:${storeId}`),
    navigate: nextPath => events.push(`navigate:${nextPath}`),
  })

  assert.equal(path, '/stores/7/dashboard')
  assert.deepEqual(events, ['check:7', 'select:owner-3:7', 'navigate:/stores/7/dashboard'])
})

test('the incomplete-store entry checks its checklist before recording selection and navigating', async () => {
  const events = []
  const steps = completeChecklist.map(step => ({ ...step }))
  steps[2].completedAt = null
  const path = await openStoreSelection('8', 'owner-3', {
    loadChecklist: async storeId => {
      events.push(`check:${storeId}`)
      return { storeId: Number(storeId), steps }
    },
    markSelected: (accountId, storeId) => events.push(`select:${accountId}:${storeId}`),
    navigate: nextPath => events.push(`navigate:${nextPath}`),
  })

  assert.equal(path, '/stores/8/onboarding')
  assert.deepEqual(events, ['check:8', 'select:owner-3:8', 'navigate:/stores/8/onboarding'])
})
