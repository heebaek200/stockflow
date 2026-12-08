import assert from 'node:assert/strict'
import test from 'node:test'
import {
  hasSkippedStoreOnboarding,
  isStoreOnboardingPending,
  markStoreOnboardingPending,
  skipStoreOnboarding,
} from '../src/pages/stores/storeOnboardingState.js'

function memoryStorage() {
  const values = new Map()
  return {
    getItem: key => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, String(value)),
  }
}

test('keeps pending and skipped onboarding state separate by account and store', () => {
  const storage = memoryStorage()
  markStoreOnboardingPending(4, 27, storage)
  assert.equal(isStoreOnboardingPending(4, 27, storage), true)
  assert.equal(isStoreOnboardingPending(4, 28, storage), false)
  assert.equal(isStoreOnboardingPending(5, 27, storage), false)

  skipStoreOnboarding(4, 27, storage)
  assert.equal(isStoreOnboardingPending(4, 27, storage), false)
  assert.equal(hasSkippedStoreOnboarding(4, 27, storage), true)
  assert.equal(hasSkippedStoreOnboarding(5, 27, storage), false)
})
