import { routes } from '../../app/routes.js'
import { MAX_PAGE } from '../../utils/pagination.js'

export const categories = { QUESTION: '질문', INFO: '정보 공유', FREE: '자유' }

/** 검색 조건과 페이지를 보존하고 목록 복귀 경로를 생성한다. */
export function listContext(search, base = routes.ownerPosts) {
  const params = new URLSearchParams(search)
  const field = params.has('authorName') ? 'authorName' : 'title'
  const keyword = params.get(field)?.trim() ?? ''
  const value = Number(params.get('page'))
  const page = Number.isInteger(value) && value >= 0 && value <= MAX_PAGE ? value : 0
  function query(number) {
    const result = new URLSearchParams({ page: number, size: 20 })
    if (keyword) result.set(field, keyword)
    return result.toString()
  }
  return {
    field, keyword, query: query(page),
    href: (suffix = '', number = page) => base + suffix + '?' + query(number),
  }
}

/** 전체 건수와 크기로 마지막 유효 페이지를 계산하며 빈 목록은 0을 반환한다. */
export function lastPage({ totalElements, size }) {
  return Math.min(MAX_PAGE, Math.max(0, Math.ceil(totalElements / size) - 1))
}

/** Java String.strip()과 같은 Character.isWhitespace 범위의 앞뒤 공백을 제거한다. */
export function stripText(value) {
  return value.replace(/^[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]+|[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]+$/gu, '')
}

/** 서버와 같은 공백 제거 및 유니코드 코드 포인트 기준으로 필수값과 길이를 검사한다. */
export function validateBoardInput(body, comment = false, allowedCategories = categories) {
  const fields = {}
  const limits = comment ? { content: 500 } : { title: 100, content: 5000 }
  if (!comment && !Object.hasOwn(allowedCategories, stripText(body.category ?? ''))) fields.category = '말머리를 선택해 주세요.'
  for (const [key, max] of Object.entries(limits)) {
    const text = stripText(body[key] ?? '')
    if (!text) fields[key] = '공백이 아닌 내용을 입력해 주세요.'
    else if ([...text].length > max) fields[key] = max.toLocaleString('ko-KR') + '자 이하로 입력해 주세요.'
    else if (key === 'title' && /[\n\r\u0085\u2028\u2029]/u.test(text)) fields[key] = '제목은 한 줄로 입력해 주세요.'
  }
  return fields
}
