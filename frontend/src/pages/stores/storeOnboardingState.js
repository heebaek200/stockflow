function readIds(storage, key) {
  try {
    const value = JSON.parse(storage.getItem(key) ?? '[]')
    return new Set(Array.isArray(value) ? value.map(String) : [])
  } catch {
    return new Set()
  }
}

function key(kind, accountId) {
  return `stockflow.store-onboarding.${kind}.${accountId}`
}

/** 새 점포에서 사용자가 첫 설정 안내를 아직 열지 않았는지 기록한다. */
export function markStoreOnboardingPending(accountId, storeId, storage = globalThis.localStorage) {
  const ids = readIds(storage, key('pending', accountId))
  ids.add(String(storeId))
  storage.setItem(key('pending', accountId), JSON.stringify([...ids]))
}

/** 점포가 첫 설정 안내 대기 상태인지 확인한다. */
export function isStoreOnboardingPending(accountId, storeId, storage = globalThis.localStorage) {
  return readIds(storage, key('pending', accountId)).has(String(storeId))
}

/** 사용자가 안내를 건너뛴 점포로 기록하고 신규 점포 대기 상태를 해제한다. */
export function skipStoreOnboarding(accountId, storeId, storage = globalThis.localStorage) {
  const skippedKey = key('skipped', accountId)
  const skipped = readIds(storage, skippedKey)
  skipped.add(String(storeId))
  storage.setItem(skippedKey, JSON.stringify([...skipped]))

  const pendingKey = key('pending', accountId)
  const pending = readIds(storage, pendingKey)
  pending.delete(String(storeId))
  storage.setItem(pendingKey, JSON.stringify([...pending]))
}

/** 이전에 첫 설정 안내를 건너뛴 점포인지 확인한다. */
export function hasSkippedStoreOnboarding(accountId, storeId, storage = globalThis.localStorage) {
  return readIds(storage, key('skipped', accountId)).has(String(storeId))
}
