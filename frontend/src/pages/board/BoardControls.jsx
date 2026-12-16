import { useEffect, useRef, useState } from 'react'
import { Button } from '../../components/ui/Button.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { lastPage } from './board.js'

export const fieldStyle = 'block w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5 font-normal'
export const primaryLink = 'rounded-lg bg-[#204d35] px-4 py-2.5 text-sm font-semibold text-white'
export const actions = 'flex flex-wrap items-center justify-end gap-3 text-sm font-semibold'

export function useRead(load) {
  const [response, setResponse] = useState({})
  const [attempt, retry] = useState(0)
  const result = response.load === load && response.attempt === attempt ? response : {}
  useEffect(() => {
    let current = true
    load().then(data => {
      if (current) setResponse({ load, attempt, data })
    }, error => {
      if (current) setResponse({ load, attempt, error })
    })
    return () => { current = false }
  }, [load, attempt])
  if (result.data) return result
  return { status: result.error ? <div className="space-y-3">
    {result.error.status === 404 ? <StatusMessage error>삭제되었거나 존재하지 않는 글입니다.</StatusMessage>
      : <><FormError error={result.error} /><Button secondary onClick={() => retry(attempt + 1)}>다시 조회</Button></>}
  </div> : <StatusMessage>불러오는 중입니다.</StatusMessage>, error: result.error }
}

// 같은 렌더에서 연달아 발생한 제출도 한 번만 전송한다.
export function useChange({ redirect = false } = {}) {
  const locked = useRef(false)
  const active = useRef(true)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState()
  useEffect(() => {
    active.current = true
    return () => { active.current = false }
  }, [])
  async function run(send, success) {
    if (locked.current) return
    locked.current = true
    setPending(true)
    setError(undefined)
    try {
      const result = await send()
      if (active.current) success(result)
      // 글 저장·삭제는 다음 문서가 열릴 때까지 다시 제출할 수 없게 한다.
      if (redirect) return
    } catch (failure) {
      if (active.current) setError(failure)
    }
    locked.current = false
    if (active.current) setPending(false)
  }
  return { pending, error, run, clear: () => setError(undefined) }
}

export function Pager({ data, move, disabled }) {
  const last = lastPage(data)
  return <nav aria-label="페이지 이동" className="flex items-center justify-center gap-4 text-sm">
    <Button secondary disabled={disabled || !data.page} onClick={() => move(data.page - 1)}>이전</Button>
    <span aria-current="page">{data.page + 1} / {last + 1}</span>
    <Button secondary disabled={disabled || data.page >= last} onClick={() => move(data.page + 1)}>다음</Button>
  </nav>
}

export function Author({ item }) {
  return <div className="flex flex-wrap items-center gap-x-3 text-sm text-[#536759]">
    <span className="whitespace-pre-wrap">{item.authorName}</span>
    <time dateTime={item.createdAt}>{new Date(item.createdAt).toLocaleString('ko-KR', {
      timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'short',
    })}</time>
  </div>
}

export function Disclosure({ name }) {
  return <div className="whitespace-pre-wrap"><StatusMessage><strong>{name}</strong> 이름으로 전체 점주에게 공개됩니다.</StatusMessage></div>
}

export function ContentField({ comment, error, ...props }) {
  return <label className="grid gap-2 text-sm font-semibold">
    {comment ? '댓글' : '본문'} (최대 {comment ? '500' : '5,000'}자)
    <textarea name="content" className={fieldStyle} rows={comment ? 3 : 12} aria-invalid={!!error} {...props} />
    <StatusMessage error>{error}</StatusMessage>
  </label>
}
