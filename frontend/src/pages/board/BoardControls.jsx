import { useEffect, useRef, useState } from 'react'
import { Button } from '../../components/ui/Button.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { lastPage } from './board.js'

export const fieldStyle = 'block w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5 font-normal'
export const primaryLink = 'rounded-lg bg-[#204d35] px-4 py-2.5 text-sm font-semibold text-white'
export const actions = 'flex flex-wrap items-center justify-end gap-3 text-sm font-semibold'

/** 조회 상태를 관리하며 이전 요청의 지연 응답과 화면 이탈 후 결과를 폐기한다. */
export function useRead(load) {
  const [response, setResponse] = useState({})
  const [attempt, retry] = useState(0)
  const result = response.load === load && response.attempt === attempt ? response : {}
  useEffect(() => {
    let current = true
    const controller = new AbortController()
    load(controller.signal).then(data => {
      if (current) setResponse({ load, attempt, data })
    }, error => {
      if (current) setResponse({ load, attempt, error })
    })
    return () => {
      current = false
      controller.abort()
    }
  }, [load, attempt])
  if (result.data) return result
  return { status: result.error ? <div className="space-y-3">
    {result.error.status === 404 ? <StatusMessage error>삭제되었거나 존재하지 않는 글입니다.</StatusMessage>
      : <><FormError error={result.error} /><Button secondary onClick={() => retry(attempt + 1)}>다시 조회</Button></>}
  </div> : <StatusMessage>불러오는 중입니다.</StatusMessage>, error: result.error }
}

/** 중복 제출을 방지하며 실패·일반 성공 후 잠금을 해제한다. redirect 성공 시 화면 이동 전 재제출을 막도록 잠금을 유지한다. */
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

/** 서버 응답을 기준으로 이전·다음 페이지 이동을 제공한다. */
export function Pager({ data, move, disabled }) {
  const last = lastPage(data)
  return <nav aria-label="페이지 이동" className="flex items-center justify-center gap-4 text-sm">
    <Button secondary disabled={disabled || !data.page} onClick={() => move(data.page - 1)}>이전</Button>
    <span aria-current="page">{data.page + 1} / {last + 1}</span>
    <Button secondary disabled={disabled || data.page >= last} onClick={() => move(data.page + 1)}>다음</Button>
  </nav>
}

/** 공개 이름을 일반 텍스트로 표시하고 작성 시각을 한국 시간으로 출력한다. */
export function Author({ item }) {
  return <div className="flex flex-wrap items-center gap-x-3 text-sm text-[#536759]">
    <span className="whitespace-pre-wrap">{item.authorName}</span>
    {item.authorRole && <span>{item.authorRole === 'OWNER' ? '점주' : '점원'}</span>}
    <time dateTime={item.createdAt}>{new Date(item.createdAt).toLocaleString('ko-KR', {
      timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'short',
    })}</time>
  </div>
}

/** 입력 전에 게시판의 공개 이름·역할·공개 범위를 안내한다. */
export function Disclosure({ name, role, scope = '전체 점주' }) {
  return <div className="whitespace-pre-wrap"><StatusMessage><strong>{name}</strong>{role && ` (${role === 'OWNER' ? '점주' : '점원'})`} 이름으로 {scope}에게 공개됩니다.</StatusMessage></div>
}

/** 필수 본문·댓글 입력란과 필드 오류를 표시한다. */
export function ContentField({ comment, error, ...props }) {
  return <label className="grid gap-2 text-sm font-semibold">
    {comment ? '댓글' : '본문'} (최대 {comment ? '500' : '5,000'}자)
    <textarea required name="content" className={fieldStyle} rows={comment ? 3 : 12} aria-invalid={!!error} {...props} />
    <StatusMessage error>{error}</StatusMessage>
  </label>
}
