const STORE_ACCENTS = [
  '#d38c5c', '#729b83', '#8a7bb1', '#c06f73', '#618ca5', '#b59654',
  '#2d8f90', '#bd6f9f', '#7d8951', '#5366b0', '#a45e49', '#cdbb9e',
]

/** Returns a repeatable accent color for a store ID. */
export function getStoreAccent(storeId) {
  const value = String(storeId ?? '')
  let hash = 0
  for (let index = 0; index < value.length; index += 1) hash = (hash * 31 + value.charCodeAt(index)) | 0
  return STORE_ACCENTS[Math.abs(hash) % STORE_ACCENTS.length]
}

/** Creates 3D positions from the API list order without treating region data as coordinates. */
export function getScenePositions(count) {
  if (count <= 0) return []
  const columns = Math.ceil(Math.sqrt(count))
  const rows = Math.ceil(count / columns)
  const spacing = 4.35
  return Array.from({ length: count }, (_, index) => {
    const row = Math.floor(index / columns)
    const rowCount = Math.min(columns, count - row * columns)
    const column = index % columns
    return {
      x: (column - (rowCount - 1) / 2) * spacing,
      z: (row - (rows - 1) / 2) * spacing,
    }
  })
}

/** Maps store API records into the fields used by the shared Three.js picker. */
export function toSceneStores(stores) {
  return stores.map(store => ({
    id: String(store.id),
    name: store.name,
    ...(store.location ? { location: store.location } : {}),
    accent: getStoreAccent(store.id),
  }))
}
