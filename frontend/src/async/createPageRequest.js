import { t } from '../i18n/index.js'
import { createLatestRequest } from './createLatestRequest.js'
import { DEFAULT_PAGE_SIZE, pageInfo, pageNumber } from '../utils/pagination.js'

/** 최신 목록 응답만 반영하고 범위를 벗어난 빈 페이지를 한 번 보정한다. */
export function createPageRequest(fetchPage, { enabled = true, keepPreviousDataOnRefresh = false } = {}) {
  return createLatestRequest(async ({
    page = 0, size = DEFAULT_PAGE_SIZE, filters, newest = false, signal: callerSignal,
  }, requestSignal) => {
    if (!Number.isInteger(size) || size < 1 || size > 100) throw new RangeError(t("createpagerequest.pageSizeMustBeBetween1And100"))
    const signal = callerSignal ? AbortSignal.any([requestSignal, callerSignal]) : requestSignal
    async function read(target) {
      signal.throwIfAborted()
      const data = await fetchPage({ page: target, size, filters, signal })
      signal.throwIfAborted()
      return { ...data, page: pageNumber(data.page ?? target), size: Number(data.size ?? size) }
    }

    const data = await read(pageNumber(page))
    const { lastPage } = pageInfo(data)
    if (data.page !== lastPage && (newest || (data.items.length === 0 && data.page > lastPage))) {
      const corrected = await read(lastPage)
      // 조회 중에 다시 삭제되면 오류로 표시하고 다음 재시도에서 최신 범위를 확인한다.
      if (corrected.items.length === 0 && corrected.page > pageInfo(corrected).lastPage) {
        throw new Error(t("createpagerequest.theListHasChangedPleaseReloadIt"))
      }
      return corrected
    }
    return data
  }, {
    initialStatus: enabled ? 'loading' : 'idle',
    isEmpty: data => data.items.length === 0,
    keepPreviousDataOnRefresh,
  })
}
