/** Filters stores by the visible name, location, or stable ID. */
export function filterStores(stores, query) {
  const normalizedQuery = query.trim().toLocaleLowerCase('ko-KR')
  if (!normalizedQuery) return stores

  return stores.filter(store => [store.name, store.location, store.id]
    .some(value => value.toLocaleLowerCase('ko-KR').includes(normalizedQuery)))
}

/** Returns the adjacent store ID for supported list navigation keys. */
export function getNextStoreId(stores, currentStoreId, key) {
  if (!stores.length) return null
  const currentIndex = Math.max(0, stores.findIndex(store => store.id === currentStoreId))

  if (key === 'Home') return stores[0].id
  if (key === 'End') return stores[stores.length - 1].id
  if (key === 'ArrowDown' || key === 'ArrowRight') return stores[Math.min(stores.length - 1, currentIndex + 1)].id
  if (key === 'ArrowUp' || key === 'ArrowLeft') return stores[Math.max(0, currentIndex - 1)].id
  return null
}

/** Creates optional synthetic entries for search and keyboard scaling checks. */
export function createDemoStores(count) {
  const stores = [
    { id: 'store-101', name: '해운대점', location: '부산 해운대구', accent: '#d38c5c' },
    { id: 'store-202', name: '광안리점', location: '부산 수영구', accent: '#729b83' },
    { id: 'store-303', name: '서면점', location: '부산 부산진구', accent: '#8a7bb1' },
    { id: 'store-404', name: '남포점', location: '부산 중구', accent: '#c06f73' },
    { id: 'store-505', name: '센텀점', location: '부산 해운대구', accent: '#618ca5' },
    { id: 'store-606', name: '동래점', location: '부산 동래구', accent: '#b59654' },
    { id: 'store-707', name: '기장점', location: '부산 기장군', accent: '#729b83' },
  ]
  const accents = ['#8a7bb1', '#c06f73', '#618ca5', '#b59654']

  for (let index = stores.length; index < count; index += 1) {
    const number = index + 1
    stores.push({
      id: `store-${String(number).padStart(3, '0')}`,
      name: `검증 점포 ${String(number).padStart(2, '0')}`,
      location: `부산 검증구 ${number}동`,
      accent: accents[index % accents.length],
    })
  }

  return stores
}

/** Arranges up to seven featured store models in a centered one- or two-row scene. */
export function getScenePositions(count) {
  if (count <= 4) {
    return Array.from({ length: count }, (_, index) => ({
      x: (index - (count - 1) / 2) * 3.2,
      z: 0,
    }))
  }

  const backRowCount = Math.ceil(count / 2)
  const frontRowCount = count - backRowCount
  const rowPositions = (rowCount, z) => Array.from({ length: rowCount }, (_, index) => ({
    x: (index - (rowCount - 1) / 2) * 3.2,
    z,
  }))

  return [...rowPositions(backRowCount, -1.6), ...rowPositions(frontRowCount, 1.6)]
}
