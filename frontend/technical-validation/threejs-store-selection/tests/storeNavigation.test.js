import test from 'node:test'
import assert from 'node:assert/strict'
import { createDemoStores, filterStores, getNextStoreId, getScenePositions } from '../src/store-selection/storeNavigation.js'

const stores = [
  { id: 'store-101', name: '해운대점', location: '부산 해운대구' },
  { id: 'store-202', name: '광안리점', location: '부산 수영구' },
  { id: 'store-303', name: '서면점', location: '부산 부산진구' },
]

test('store search matches name, location, and ID without case sensitivity', () => {
  assert.deepEqual(filterStores(stores, '광안리'), [stores[1]])
  assert.deepEqual(filterStores(stores, '부산진'), [stores[2]])
  assert.deepEqual(filterStores(stores, 'STORE-101'), [stores[0]])
})

test('expanded validation data has the requested size and unique IDs', () => {
  const expandedStores = createDemoStores(40)
  assert.equal(expandedStores.length, 40)
  assert.equal(new Set(expandedStores.map(store => store.id)).size, 40)
  assert.equal(expandedStores[0].id, 'store-101')
  assert.equal(expandedStores[1].id, 'store-202')
  assert.deepEqual(filterStores(expandedStores, '검증 점포 39').map(store => store.id), ['store-039'])
})

test('the default scene contains seven named stores in a visible two-row layout', () => {
  const sampleStores = createDemoStores(7)
  const positions = getScenePositions(sampleStores.length)

  assert.equal(sampleStores.length, 7)
  assert.deepEqual(sampleStores.slice(0, 7).map(store => store.name), [
    '해운대점', '광안리점', '서면점', '남포점', '센텀점', '동래점', '기장점',
  ])
  assert.equal(positions.length, 7)
  assert.equal(new Set(positions.map(position => position.z)).size, 2)
  assert.ok(Math.max(...positions.map(position => Math.abs(position.x))) <= 4.81)
})

test('keyboard navigation moves by arrow keys and jumps to list boundaries', () => {
  assert.equal(getNextStoreId(stores, 'store-101', 'ArrowDown'), 'store-202')
  assert.equal(getNextStoreId(stores, 'store-101', 'ArrowRight'), 'store-202')
  assert.equal(getNextStoreId(stores, 'store-202', 'ArrowUp'), 'store-101')
  assert.equal(getNextStoreId(stores, 'store-202', 'ArrowLeft'), 'store-101')
  assert.equal(getNextStoreId(stores, 'store-202', 'Home'), 'store-101')
  assert.equal(getNextStoreId(stores, 'store-202', 'End'), 'store-303')
})

test('keyboard navigation stays within the filtered list', () => {
  assert.equal(getNextStoreId([stores[1]], 'store-202', 'ArrowDown'), 'store-202')
  assert.equal(getNextStoreId(stores, 'store-303', 'ArrowDown'), 'store-303')
  assert.equal(getNextStoreId(stores, 'store-101', 'ArrowUp'), 'store-101')
  assert.equal(getNextStoreId(stores, 'store-202', 'Enter'), null)
})
