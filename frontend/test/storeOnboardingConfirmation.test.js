import assert from 'node:assert/strict'
import test from 'node:test'
import {
  createOnboardingConfirmationGate,
  onboardingConfirmationButtonState,
  submitOnboardingConfirmation,
} from '../src/pages/stores/storeOnboardingConfirmation.js'

test('locks every confirmation button while one step is being confirmed', () => {
  assert.deepEqual(onboardingConfirmationButtonState({ code: 'REORDER_SETTINGS' }, 'REORDER_SETTINGS'), { disabled: true, confirming: true })
  assert.deepEqual(onboardingConfirmationButtonState({ code: 'REORDER_SETTINGS' }, 'ALERT_SETTINGS'), { disabled: true, confirming: false })
  assert.deepEqual(onboardingConfirmationButtonState({ code: null }, 'ALERT_SETTINGS'), { disabled: false, confirming: false })
})

test('ignores overlapping confirmations and releases the gate after success or failure', async () => {
  const gate = createOnboardingConfirmationGate()
  let resolveFirst
  let calls = 0
  const first = gate.run(() => {
    calls += 1
    return new Promise(resolve => { resolveFirst = resolve })
  })

  await gate.run(() => { calls += 1 })
  assert.equal(calls, 1)

  resolveFirst('saved')
  assert.equal(await first, 'saved')
  assert.equal(await gate.run(() => { calls += 1; return 'retry' }), 'retry')
  assert.equal(calls, 2)

  await assert.rejects(gate.run(() => { throw new Error('request failed') }), /request failed/)
  assert.equal(await gate.run(() => 'retry after failure'), 'retry after failure')
})

test('preserves checklist state and exposes a retryable error after failure, then applies server state on retry', async () => {
  const originalSteps = [{ stepCode: 'REORDER_SETTINGS', completedAt: null }]
  let visibleSteps = originalSteps
  let action = { code: null, errorCode: null, error: null }
  let shouldFail = true
  const setAction = update => { action = typeof update === 'function' ? update(action) : update }
  const send = async stepCode => {
    if (shouldFail) throw new Error('confirmation rejected')
    return { steps: [{ stepCode, completedAt: '2026-12-10T00:00:00Z' }] }
  }

  await submitOnboardingConfirmation({ stepCode: 'REORDER_SETTINGS', send, setSteps: value => { visibleSteps = value }, setAction })
  assert.deepEqual(visibleSteps, originalSteps)
  assert.equal(action.code, null)
  assert.equal(action.errorCode, 'REORDER_SETTINGS')
  assert.equal(action.error.message, 'confirmation rejected')

  shouldFail = false
  await submitOnboardingConfirmation({ stepCode: 'REORDER_SETTINGS', send, setSteps: value => { visibleSteps = value }, setAction })
  assert.equal(action.code, null)
  assert.equal(action.error, null)
  assert.equal(visibleSteps.find(step => step.code === 'REORDER_SETTINGS').completedAt, '2026-12-10T00:00:00Z')
})
