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

/** 다른 탭의 선택 변경·삭제와 방문 기록 복원 시 현재 계정의 선택을 다시 확인한다. */
export function subscribeStoreSelection(accountId, recheck) {
  function onStorage(event) {
    if (event.key === null || event.key === key(accountId)) recheck()
  }
  window.addEventListener('storage', onStorage)
  window.addEventListener('pageshow', recheck)
  window.addEventListener('focus', recheck)
  return () => {
    window.removeEventListener('storage', onStorage)
    window.removeEventListener('pageshow', recheck)
    window.removeEventListener('focus', recheck)
  }
}

/** 로그인 계정별 선택 점포를 저장한다. null이면 선택을 지운다. */
export function markStoreSelected(accountId, storeId, storage = browserStorage()) {
  if (!accountId || !storage) return
  try {
    if (storeId === null) storage.removeItem(key(accountId))
    else storage.setItem(key(accountId), String(storeId))
  } catch {
    // 브라우저 저장소가 차단되어도 점포 화면에서 API 오류 처리를 계속한다.
  }
}
