import assert from 'node:assert/strict'
import test from 'node:test'
import { canConfirmOnboardingSettings } from '../src/pages/stores/storeOnboardingPolicy.js'

test('allows confirmation before first payment and with an active entitlement only', () => {
  assert.equal(canConfirmOnboardingSettings({ role: 'OWNER', ownerContext: { entitlementState: 'NOT_PURCHASED' } }), true)
  assert.equal(canConfirmOnboardingSettings({ role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }), true)
  assert.equal(canConfirmOnboardingSettings({ role: 'OWNER', ownerContext: { entitlementState: 'INACTIVE' } }), false)
  assert.equal(canConfirmOnboardingSettings({ role: 'OWNER', ownerContext: {} }), false)
  assert.equal(canConfirmOnboardingSettings({ role: 'STAFF', ownerContext: { entitlementState: 'ACTIVE' } }), false)
})
