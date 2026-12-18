import { useCallback, useState } from 'react'
import { ownerBoard } from '../../api/ownerBoardApi.js'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { useDeleteConfirmation } from '../../components/ui/Dialogs.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { lastPage, validateBoardInput } from './board.js'
import { actions, Author, ContentField, Disclosure, Pager, useChange, useRead } from './BoardControls.jsx'

/** 댓글 작업 종류와 삭제 대상별로 오류를 표시하고 변경 후 페이지를 갱신한다. */
export function Comments({ postId, name, api = ownerBoard, disclosure }) {
  const [target, setTarget] = useState({ page: 0 })
  const [editing, setEditing] = useState(null)
  const [draft, setDraft] = useState('')
  const change = useChange()
  const confirmDelete = useDeleteConfirmation(postId)
  const [operation, setOperation] = useState(null)
  const [localFields, setLocalFields] = useState({})
  const load = useCallback(async signal => {
    const result = await api.comments(postId, target.page, { signal })
    const last = lastPage(result)
    if (result.page > last || (target.latest && result.page !== last)) {
      return api.comments(postId, last, { signal })
    }
    return result
  }, [postId, target, api])
  const { data, status } = useRead(load)

  function edit(item) {
    change.clear()
    setOperation(null)
    setLocalFields({})
    setEditing(item)
  }

  function refresh(latest = false) {
    setEditing(null)
    setTarget({ page: data.page, latest })
  }

  function submit(event) {
    event.preventDefault()
    const content = new FormData(event.currentTarget).get('content')
    change.clear()
    setOperation({ kind: 'form', id: editing?.id })
    const fields = validateBoardInput({ content }, true)
    setLocalFields(fields)
    if (Object.keys(fields).length) return
    change.run(() => api.saveComment(postId, editing?.id, content), () => {
      if (!editing) setDraft('')
      refresh(!editing)
    })
  }

  async function remove(id) {
    if (await confirmDelete('댓글 삭제', '댓글을 삭제할까요?')) {
      setLocalFields({})
      setOperation({ kind: 'delete', id })
      change.run(() => api.removeComment(postId, id), () => refresh())
    }
  }

  function form(item) {
    return <form className="board-editor grid gap-3" onSubmit={submit}>
      <Disclosure name={name} {...disclosure} />
      <ContentField comment disabled={change.pending} error={localFields.content ?? (operation?.kind === 'form' ? change.error?.fields?.content : undefined)}
        {...(item ? { defaultValue: item.content } : { value: draft, onChange: e => setDraft(e.target.value) })} />
      <FormError error={operation?.kind === 'form' ? change.error : undefined} />
      <div className={actions}>
        {item && <Button secondary disabled={change.pending} onClick={() => edit(null)}>취소</Button>}
        <Button type="submit" disabled={change.pending}>{item ? '수정 저장' : '댓글 등록'}</Button>
      </div>
    </form>
  }

  return <EntryCard className="board-comments" icon="message" heading={data ? '댓글 ' + data.totalElements + '개' : '댓글'}>
    {status}
    {data && <>
      {!data.items.length && <StatusMessage kind="empty">아직 댓글이 없습니다.</StatusMessage>}
      <ol className="divide-y divide-line">
        {data.items.map(item => <li className="board-comment" key={item.id}>
          <Author item={item} />
          {editing?.id === item.id ? form(item) : <>
            <p className="board-copy">{item.content}</p>
            {item.mine === true && !editing && <div className={actions}>
              <Button secondary disabled={change.pending} onClick={() => edit(item)}><Icon name="edit" size={15} />수정</Button>
              <Button danger disabled={change.pending} onClick={() => remove(item.id)}><Icon name="trash" size={15} />댓글 삭제</Button>
            </div>}
            {operation?.kind === 'delete' && operation.id === item.id && <FormError error={change.error} />}
          </>}
        </li>)}
      </ol>
      {data.items.length > 0 && <Pager data={data} disabled={change.pending || !!editing} move={page => {
        change.clear()
        setOperation(null)
        setLocalFields({})
        setTarget({ page })
      }} />}
      {!editing && form()}
    </>}
  </EntryCard>
}
