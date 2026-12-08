import assert from 'node:assert/strict'
import test from 'node:test'
import { getSelectedStoreId, markStoreSelected } from '../src/pages/stores/storeSelectionState.js'

function memoryStorage() {
  const values = new Map()
  return {
    getItem: key => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, String(value)),
  }
}

test('remembers the selected store separately for each account', async () => {
  const storage = memoryStorage()

  markStoreSelected(4, 27, storage)

  assert.equal(getSelectedStoreId(4, storage), '27')
  assert.equal(getSelectedStoreId(5, storage), null)
})
