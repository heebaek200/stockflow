import { t } from '../../i18n/index.js'
import { TranslatedText } from '../../i18n/TranslatedText.jsx'
import { useCallback, useState } from 'react'
import { ownerBoard } from '../../api/ownerBoardApi.js'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { useDeleteConfirmation } from '../../components/ui/Dialogs.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { validateBoardInput } from './board.js'
import { actions, Author, boardReadState, ContentField, Disclosure, Pager, useChange } from './BoardControls.jsx'
import { usePagedList } from '../../hooks/usePagedList.js'

/** 댓글 작업 종류와 삭제 대상별로 오류를 표시하고 변경 후 페이지를 갱신한다. */
export function Comments({ postId, name, api = ownerBoard, disclosure, storeId }) {
  const [editing, setEditing] = useState(null)
  const [draft, setDraft] = useState('')
  const change = useChange()
  const confirmDelete = useDeleteConfirmation(postId)
  const [operation, setOperation] = useState(null)
  const [localFields, setLocalFields] = useState({})
  const load = useCallback(({ page, size, signal }) => api.comments(postId, page, { size, signal }), [postId, api])
  const list = usePagedList(load)
  const { data, status } = boardReadState(list, list.retry)

  function edit(item) {
    change.clear()
    setOperation(null)
    setLocalFields({})
    setEditing(item)
  }

  function refresh(latest = false) {
    setEditing(null)
    list.refresh(data.page, { newest: latest })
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
    if (await confirmDelete(t("comments.deleteComment"), t("comments.deleteThisComment"))) {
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
        {item && <Button secondary disabled={change.pending} onClick={() => edit(null)}>{t("dialogs.cancel")}</Button>}
        <Button type="submit" disabled={change.pending}>{item ? t("comments.saveChanges") : t("comments.postComment")}</Button>
      </div>
    </form>
  }

  return <EntryCard className="board-comments" icon="message" heading={data ? t("boardcontrols.comments") + " " + data.totalElements + t("comments.units") : t("boardcontrols.comments")}>
    {status}
    {data && <>
      {!data.items.length && <StatusMessage kind="empty">{t("comments.noCommentsYet")}</StatusMessage>}
      <ol className="divide-y divide-line">
        {data.items.map(item => <li className="board-comment" key={item.id}>
          <Author item={item} />
          {editing?.id === item.id ? form(item) : <>
            <p className="board-copy"><TranslatedText source={item.content} target={{ resourceType: storeId ? 'HANDOVER_COMMENT' : 'OWNER_COMMENT', resourceId: item.id,
              sourceVersion: item.translationSourceVersion, postId, fields: ['content'], ...(storeId ? { storeId } : {}) }} /></p>
            {item.mine === true && !editing && <div className={actions}>
              <Button secondary disabled={change.pending} onClick={() => edit(item)}><Icon name="edit" size={15} />{t("comments.edit")}</Button>
              <Button danger disabled={change.pending} onClick={() => remove(item.id)}><Icon name="trash" size={15} />{t("comments.deleteComment")}</Button>
            </div>}
            {operation?.kind === 'delete' && operation.id === item.id && <FormError error={change.error} />}
          </>}
        </li>)}
      </ol>
      {data.items.length > 0 && <Pager data={data} disabled={change.pending || !!editing} move={page => {
        change.clear()
        setOperation(null)
        setLocalFields({})
        list.setPage(page)
      }} />}
      {!editing && form()}
    </>}
  </EntryCard>
}
