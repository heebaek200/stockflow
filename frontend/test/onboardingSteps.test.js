import assert from 'node:assert/strict'
import test from 'node:test'
import { onboardingProgress, onboardingSteps } from '../src/pages/stores/onboardingSteps.js'

test('maps only server completion timestamps to the five ordered onboarding steps', () => {
  const progress = onboardingProgress([
    { stepCode: 'STORE_REGISTRATION', completedAt: '2026-12-01T10:00:00+09:00' },
    { stepCode: 'ALERT_SETTINGS', completedAt: '2026-12-02T10:00:00+09:00' },
  ])
  assert.deepEqual(progress.map(step => [step.code, Boolean(step.completedAt)]), [
    ['STORE_REGISTRATION', true], ['ITEM_SETUP', false], ['INITIAL_STOCK', false],
    ['REORDER_SETTINGS', false], ['ALERT_SETTINGS', true],
  ])
  assert.equal(progress[1].href('7'), '/stores/7/items')
  assert.equal(progress[3].href('7'), '/stores/7/settings#reorder-settings')
})

test('leaves every step incomplete when checklist data is unavailable', () => {
  assert.equal(onboardingProgress().length, onboardingSteps.length)
  assert.ok(onboardingProgress().every(step => step.completedAt === null))
})
