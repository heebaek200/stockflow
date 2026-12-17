import { assertAllPagesAccessible } from '../../utils/pagination.js'

/** 소유 점포와 점원 목록을 API의 페이지 계약에 따라 끝까지 조회한다. */
export async function fetchAllPages(fetchPage, filter = {}, signal) {
  const first = await fetchPage({ ...filter, page: 0, size: 100, signal })
  let items = first.items ?? []
  assertAllPagesAccessible(first.totalElements ?? items.length, first.size || 100)
  const pages = Math.ceil((first.totalElements ?? items.length) / (first.size || 100))
  for (let page = 1; page < pages; page++) {
    items = items.concat((await fetchPage({ ...filter, page, size: first.size || 100, signal })).items ?? [])
  }
  return items
}

export function assignmentFailure(error) {
  if (error.code === 'ENTITLEMENT_REQUIRED') return new Error('이용권이 만료되었거나 유효하지 않습니다. 이용권을 확인해 주세요.')
  if (error.status === 403) return new Error('점원 배정과 권한을 변경할 권한이 없습니다.')
  if (error.status === 409) return new Error('다른 변경과 충돌했습니다. 최신 목록을 확인한 뒤 다시 시도해 주세요.')
  return new Error(error.message || '요청을 처리하지 못했습니다. 다시 시도해 주세요.')
}

/** 변경 결과와 서버 상태 확인 결과를 분리한다. 거절된 요청도 최신 상태를 확인한다. */
export async function changeAssignment(save, refresh) {
  let saved = false, error, refreshError
  try { await save(); saved = true }
  catch (failure) { error = assignmentFailure(failure) }
  try { await refresh() }
  catch {
    refreshError = new Error(saved
      ? '변경은 저장되었지만 목록을 새로 불러오지 못했습니다. 목록을 다시 확인해 주세요.'
      : '최신 상태를 확인하지 못했습니다. 목록을 다시 불러온 뒤 작업해 주세요.')
  }
  return { saved, error, refreshError }
}
