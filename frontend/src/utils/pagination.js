import { t } from '../i18n/index.js'
﻿export const MAX_PAGE = 21_474_836

export const DEFAULT_PAGE_SIZE = 20

/** 요청 가능한 0 기반 페이지 번호를 정규화한다. */
export function pageNumber(value) {
    const page = Number(value)
    return Number.isInteger(page) && page >= 0 && page <= MAX_PAGE ? page : 0
}

/** 64비트 전체 건수를 보존해 이동 범위와 화면 표시 페이지를 계산한다. */
export function pageInfo({ page = 0, size = DEFAULT_PAGE_SIZE, totalElements }) {
    page = pageNumber(page)
    const total = BigInt(totalElements)
    const pageSize = BigInt(size)
    const count = (total + pageSize - 1n) / pageSize
    const totalPages = Number(count > BigInt(MAX_PAGE + 1) ? BigInt(MAX_PAGE + 1) : count)
    const lastPage = Math.max(0, totalPages - 1)
    return { page, total, totalPages, lastPage, hasPrevious: page > 0, hasNext: page < lastPage }
}

export function isMaxPage(page) {
    return BigInt(page) >= BigInt(MAX_PAGE)
}

/** 전체 조회가 서버 페이지 상한 안에서 가능한지 확인한다. */
export function assertAllPagesAccessible(totalElements, size) {
    if (BigInt(totalElements) > (BigInt(MAX_PAGE) + 1n) * BigInt(size)) {
        throw new Error(t("pagination.tooMuchDataToLoadTheFullList"))
    }
}

/** 페이지 이동 UI가 없는 점포·점원·선택지 화면에 전체 목록을 제공한다. */
export async function fetchAllPages(fetchPage, filters, signal) {
    const items = []
    let size = 100
    for (let page = 0; ; page += 1) {
        signal?.throwIfAborted()
        const result = await fetchPage({ ...filters, page, size, signal })
        signal?.throwIfAborted()
        const rows = result.items ?? []
        size = result.size || size
        const totalElements = result.totalElements ?? rows.length
        assertAllPagesAccessible(totalElements, size)
        items.push(...rows)
        if (!rows.length || !pageInfo({ page, size, totalElements }).hasNext) return items
    }
}
