export const MAX_PAGE = 21_474_836

export function isMaxPage(page) {
    return BigInt(page) >= BigInt(MAX_PAGE)
}

/** 전체 조회가 서버 페이지 상한 안에서 가능한지 확인한다. */
export function assertAllPagesAccessible(totalElements, size) {
    if (BigInt(totalElements) > (BigInt(MAX_PAGE) + 1n) * BigInt(size)) {
        throw new Error('데이터가 너무 많아 전체 목록을 불러올 수 없습니다.')
    }
}
