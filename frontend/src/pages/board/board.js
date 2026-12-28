import { currentLanguage } from "../../i18n/index.js"
import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { routes } from '../../app/routes.js'
import { DEFAULT_PAGE_SIZE, pageInfo, pageNumber } from '../../utils/pagination.js'

export const categories = catalog({ QUESTION: fixed("board.question"), INFO: fixed("board.informationSharing"), FREE: fixed("board.generalDiscussion") })

/** 검색 조건과 페이지를 보존하고 목록 복귀 경로를 생성한다. */
export function listContext(search, base = routes.ownerPosts) {
  const params = new URLSearchParams(search)
  const field = params.has('authorName') ? 'authorName' : 'title'
  const keyword = params.get(field)?.trim() ?? ''
  const page = pageNumber(params.get('page'))
  function query(number) {
    const result = new URLSearchParams({ page: number, size: DEFAULT_PAGE_SIZE })
    if (keyword) result.set(field, keyword)
    return result.toString()
  }
  return {
    field, keyword, page, query: query(page),
    href: (suffix = '', number = page) => base + suffix + '?' + query(number),
  }
}

/** 전체 건수와 크기로 마지막 유효 페이지를 계산하며 빈 목록은 0을 반환한다. */
export function lastPage(data) {
  return pageInfo(data).lastPage
}

/** Java String.strip()과 같은 Character.isWhitespace 범위의 앞뒤 공백을 제거한다. */
export function stripText(value) {
  return value.replace(/^[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]+|[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]+$/gu, '')
}

/** 서버와 같은 공백 제거 및 유니코드 코드 포인트 기준으로 필수값과 길이를 검사한다. */
export function validateBoardInput(body, comment = false, allowedCategories = categories) {
  const fields = {}
  const limits = comment ? { content: 500 } : { title: 100, content: 5000 }
  if (!comment && !Object.hasOwn(allowedCategories, stripText(body.category ?? ''))) fields.category = t("board.selectACategory")
  for (const [key, max] of Object.entries(limits)) {
    const text = stripText(body[key] ?? '')
    if (!text) fields[key] = t("board.enterNonblankContent")
    else if ([...text].length > max) fields[key] = max.toLocaleString(currentLanguage()) + t("board.charactersOrFewer")
    else if (key === 'title' && /[\n\r\u0085\u2028\u2029]/u.test(text)) fields[key] = t("board.enterTheTitleOnOneLine")
  }
  return fields
}
