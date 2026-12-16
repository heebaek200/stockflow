import { routes } from '../../app/routes.js'

export const categories = { QUESTION: '질문', INFO: '정보 공유', FREE: '자유' }

export function listContext(search) {
  const params = new URLSearchParams(search)
  const field = params.has('authorName') ? 'authorName' : 'title'
  const keyword = params.get(field)?.trim() ?? ''
  const value = Number(params.get('page'))
  const page = Number.isInteger(value) && value >= 0 && value <= 21474836 ? value : 0
  function query(number) {
    const result = new URLSearchParams({ page: number, size: 20 })
    if (keyword) result.set(field, keyword)
    return result.toString()
  }
  return {
    field, keyword, query: query(page),
    href: (suffix = '', number = page) => routes.ownerPosts + suffix + '?' + query(number),
  }
}

export function lastPage({ totalElements, size }) {
  return Math.max(0, Math.ceil(totalElements / size) - 1)
}
