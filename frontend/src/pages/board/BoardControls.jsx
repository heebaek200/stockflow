import { currentLanguage } from "../../i18n/index.js"
import { t } from '../../i18n/index.js'
import { useEffect, useId, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { Button } from '../../components/ui/Button.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { stripText } from './board.js'
import { Pagination } from '../../components/ui/Pagination.jsx'

export const fieldStyle = 'block field font-normal'
export const actions = 'board-actions'

/** 조회 상태를 관리하며 이전 요청의 지연 응답과 화면 이탈 후 결과를 폐기한다. */
export function useRead(load) {
  const [attempt, retry] = useState(0)
  const request = useMemo(
      () => createLatestRequest(signal => load(signal)),
      [load, attempt],
  )
  const state = useSyncExternalStore(
      request.subscribe,
      request.getSnapshot,
      request.getSnapshot,
  )

  useEffect(() => {
    void request.load()
    return request.cancel
  }, [request])

  return boardReadState(state, () => retry(value => value + 1))
}

/** 글 상세와 페이지 목록에 동일한 조회 및 재시도 안내를 표시한다. */
export function boardReadState(state, retry) {
  if (state.data) {
    return { data: state.data, status: null }
  }

  if (state.status === 'error') {
    return {
      status: (
          <div className="space-y-3">
            {state.error.status === 404
                ? <StatusMessage error>{t("boardcontrols.thisPostWasDeletedOrDoesNotExist")}</StatusMessage>
                : (
                    <>
                      <FormError error={state.error} />
                      <Button secondary onClick={retry}>{t("boardcontrols.reload")}</Button>
                    </>
                )}
          </div>
      ),
      error: state.error,
    }
  }

  return {
    status: <StatusMessage kind="loading">{t("boardcontrols.loading")}</StatusMessage>,
    error: state.error,
  }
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
  return <Pagination result={data} onPage={move} disabled={disabled} label={t("boardcontrols.pageNavigation")}
    className="flex items-center justify-center gap-4 text-sm"
    renderPage={({ page, totalPages }) => <span aria-current="page">{page + 1} / {Math.max(1, totalPages)}</span>} />
}

/** 공개 이름을 일반 텍스트로 표시하고 작성 시각을 한국 시간으로 출력한다. */
export function Author({ item }) {
  return <span className="board-author">
    <span className="whitespace-pre-wrap font-semibold">{item.authorName}</span>
    {item.authorRole && <span className="board-role">{item.authorRole === 'OWNER' ? t("appheader.owner") : t("appheader.staff")}</span>}
    <time dateTime={item.createdAt}>{new Date(item.createdAt).toLocaleString(currentLanguage(), {
      timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'short',
    })}</time>
  </span>
}

/** 입력 전에 게시판의 공개 이름·역할·공개 범위를 안내한다. */
export function Disclosure({ name, role, scope = t("boardcontrols.allOwners") }) {
  return <div className="board-disclosure"><Icon name="people" />
    <p className="whitespace-pre-wrap"><strong>{name}</strong>{role && ` (${role === 'OWNER' ? t("appheader.owner") : t("appheader.staff")})`}{" " + t("boardcontrols.underTheName") + " "}{scope}{t("boardcontrols.visibleTo")}</p>
  </div>
}

/** 서버의 앞뒤 공백·유니코드 검증 기준에 맞춰 본문과 댓글 길이를 안내한다. */
export function ContentField({ comment, error, ...props }) {
  const id = useId()
  const max = comment ? 500 : 5000
  const [text, setText] = useState(props.defaultValue ?? '')
  const count = [...stripText(props.value ?? text)].length
  return <div className="grid min-w-0 gap-1">
    <div className="flex items-baseline justify-between gap-2">
      <label className="text-sm font-semibold" htmlFor={id}>{comment ? t("boardcontrols.comments") : t("boardcontrols.content")}</label>
      <span id={id + '-length'} className={count > max ? 'text-xs text-danger' : 'text-xs text-muted'}>
        {count.toLocaleString(currentLanguage())} / {max.toLocaleString(currentLanguage())}{t("boardcontrols.characters")}</span>
    </div>
    <textarea required id={id} name="content" className={fieldStyle} rows={comment ? 3 : 12}
      aria-invalid={!!error || count > max} aria-describedby={id + '-length' + (error ? ' ' + id + '-error' : '')}
      placeholder={comment ? t("boardcontrols.enterAComment") : t("boardcontrols.enterContent")}
      onChange={event => setText(event.currentTarget.value)} {...props} />
    {error && <p id={id + '-error'} className="text-sm text-danger">{error}</p>}
  </div>
}
