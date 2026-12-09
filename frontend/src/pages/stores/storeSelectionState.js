function browserStorage() {
  try {
    return globalThis.localStorage
  } catch {
    return undefined
  }
}

function key(accountId) {
  return `stockflow.selected-store.${accountId}`
}

/** 로그인 계정의 선택 점포 ID를 읽는다. */
export function getSelectedStoreId(accountId, storage = browserStorage()) {
  if (!accountId || !storage) return null
  try {
    return storage.getItem(key(accountId))
  } catch {
    return null
  }
}

/** 점포 카드에서 선택한 점포를 로그인 계정별로 저장한다. */
export function markStoreSelected(accountId, storeId, storage = browserStorage()) {
  if (!accountId || !storage) return
  try {
    storage.setItem(key(accountId), String(storeId))
  } catch {
    // 브라우저 저장소가 차단되어도 점포 화면에서 API 오류 처리를 계속한다.
  }
}
