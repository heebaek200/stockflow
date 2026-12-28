import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { useCallback, useEffect, useState } from 'react'
import { ownerBoard } from '../../api/ownerBoardApi.js'
import { Icon } from '../../components/ui/Icon.jsx'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusBadge, StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useDeleteConfirmation } from '../../components/ui/Dialogs.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { categories, listContext, validateBoardInput } from './board.js'
import { actions, Author, boardReadState, ContentField, Disclosure, fieldStyle, Pager, useChange, useRead } from './BoardControls.jsx'
import { Comments } from './Comments.jsx'
import { usePageRead } from '../../hooks/usePagedList.js'
import { TranslatedText } from '../../i18n/TranslatedText.jsx'

/** 원문 버전과 게시판의 현재 점포 범위를 서버에 전달한다. */
function translationTarget(board, item, field) {
  return { resourceType: board.storeId ? 'HANDOVER_POST' : 'OWNER_POST', resourceId: item.id,
    sourceVersion: item.translationSourceVersion, fields: [field], ...(board.storeId ? { storeId: board.storeId } : {}) }
}

const ownerContext = catalog({ api: ownerBoard, categories, base: '/owner-posts', title: fixed("layoutnavigation.ownerBoard"), requireOwner: true })

/** 게시판 문맥의 API·말머리·공개 범위를 사용하고 경로에 맞는 글·댓글 화면을 표시한다. */
export function OwnerBoardPage({ account, boardRoute, board = ownerContext }) {
  if (board.requireOwner && account.role !== 'OWNER') return <Denied account={account} />
  const list = listContext(location.search, board.base)
  return <section className={boardRoute.screen === 'list' ? 'board-page' : 'board-page board-reader'}>
    {boardRoute.screen === 'list' ? <PostList list={list} board={board} /> : <>
      <div className="board-bar">
        <a href={list.href()} className="board-back"><Icon name="left" size={16} />{board.title}{" " + t("ownerboardpage.list")}</a>
        {board.storeName && <span className="board-store"><Icon name="store" size={16} />{board.storeName}</span>}
      </div>
      {boardRoute.screen === 'new' ? <PostForm name={account.displayName} list={list} board={board} />
        : <Post board={board} account={account} list={list} {...boardRoute} />}
    </>}
  </section>
}

/** 공통 권한 오류 화면을 표시한다. */
function Denied({ account }) {
  return <AccessErrorPage account={account} error={{ code: 'ACCESS_DENIED' }} />
}

/** 검색 조건을 유지하며 목록을 조회하고 페이지를 보정한다. */
function PostList({ list, board }) {
  const [field, setField] = useState(list.field)
  const [error, setError] = useState()
  const load = useCallback(({ page, signal }) => {
    const query = new URLSearchParams(list.query)
    query.set('page', page)
    return board.api.list(query.toString(), { signal })
  }, [list.query, board.api])
  const result = usePageRead(load, { page: list.page })
  const { data, status } = boardReadState(result, result.retry)
  const correction = data && data.page !== list.page ? list.href('', data.page) : null
  const current = correction ? listContext(new URL(correction, location.origin).search, board.base) : list
  useEffect(() => {
    if (correction) history.replaceState(history.state, '', correction)
  }, [correction])

  function search(event) {
    event.preventDefault()
    const keyword = new FormData(event.currentTarget).get('keyword').trim()
    if ([...keyword].length > 100) return setError(t("ownerboardpage.searchKeywordsMayContainUpTo100Characters"))
    location.assign(listContext(new URLSearchParams({ [field]: keyword }), board.base).href())
  }

  const scope = board.storeName ? board.storeName + " " + t("ownerboardpage.storeMembers") : t("boardcontrols.allOwners")
  return <>
    <div className="board-bar">
      <h1 className="page-title">{board.title}</h1>
      <a href={current.href('/new')} className="action action-primary"><Icon name="edit" size={16} />{t("ownerboardpage.newPost")}</a>
    </div>
    <EntryCard className="board-list" icon={board.storeName ? 'store' : 'people'} heading={scope}
      tools={<form role="search" aria-label={t("ownerboardpage.searchPosts")} onSubmit={search} className="board-search">
        <select aria-label={t("ownerboardpage.searchCriteria")} className={fieldStyle} value={field} onChange={e => { setField(e.target.value); setError() }}>
          <option value="title">{t("ownerboardpage.titleContains")}</option><option value="authorName">{t("ownerboardpage.authorEquals")}</option>
        </select>
        <div className="relative min-w-0">
          <Icon name="search" size={16} />
          <input type="search" className={fieldStyle} aria-label={t("ownerboardpage.searchKeyword")} name="keyword" defaultValue={list.keyword}
            aria-invalid={!!error} onChange={() => setError()} placeholder={field === 'title' ? t("ownerboardpage.searchTitles") : t("ownerboardpage.exactAuthorName")} />
        </div>
        <Button type="submit" secondary>{t("ownerboardpage.search")}</Button>
      </form>}>
      <StatusMessage error>{error}</StatusMessage>
      {status}
      <p className="text-xs text-muted">{t('board.search.originalHint')}</p>
      {data && <>
        <div className="board-summary">
          <span>{list.keyword ? t("ownerboardpage.searchResults") : t("ownerboardpage.all")} <strong>{data.totalElements}{t("headernotifications.items")}</strong>{" " + t("ownerboardpage.newestFirst")}</span>
          {list.keyword && <a href={board.base}><Icon name="refresh" size={14} />{t("ownerboardpage.viewAll")}</a>}
        </div>
        {!data.items.length ? <StatusMessage kind="empty">{list.keyword ? t("ownerboardpage.noSearchResults") : t("ownerboardpage.noPostsYet")}</StatusMessage>
          : <ul className="board-rows">
            {data.items.map(item => <li key={item.id}>
              <a href={current.href('/' + item.id)}>
                <Category post={item} categories={board.categories} />
                <span className="grid min-w-0 gap-1">
                  <strong className="whitespace-pre-wrap"><TranslatedText source={item.title} target={translationTarget(board,item,'title')} /></strong>
                  <Author item={item} />
                </span>
                <Icon name="right" size={16} />
              </a>
            </li>)}
          </ul>}
        {data.items.length > 0 && <Pager data={data} move={page => location.assign(current.href('', page))} />}
      </>}
    </EntryCard>
  </>
}

/** 게시판별 말머리를 같은 위치에 표시하고 문구와 색상으로 구분한다. */
function Category({ post, categories }) {
  const kind = { INFO: 'success', INVENTORY: 'success', FREE: 'empty', FACILITY: 'warning', CUSTOMER_SERVICE: 'empty' }
  return <StatusBadge kind={kind[post.category] ?? 'info'}>{categories[post.category]}</StatusBadge>
}

/** 글 상세와 본인 변경 메뉴 및 댓글을 제공한다. */
function Post({ postId, screen, list, account, board }) {
  const load = useCallback(signal => board.api.detail(postId, { signal }), [postId, board.api])
  const { data: post, status } = useRead(load)
  const confirmDelete = useDeleteConfirmation(postId)
  const change = useChange({ redirect: true })
  if (!post) return status
  if (screen === 'edit') return post.mine === true
    ? <PostForm post={post} list={list} name={account.displayName} board={board} /> : <Denied account={account} />

  async function remove() {
    if (await confirmDelete(t("ownerboardpage.deletePost"), t("ownerboardpage.deletingThisPostAlsoDeletesItsCommentsContinue"))) {
      change.run(() => board.api.remove(postId), () => location.replace(list.href()))
    }
  }
  return <>
    <article className="panel board-post">
      <header className="grid gap-2">
        <Category post={post} categories={board.categories} />
        <h1 className="page-title whitespace-pre-wrap"><TranslatedText source={post.title} target={translationTarget(board,post,'title')} /></h1>
        <Author item={post} />
      </header>
      <p className="board-copy border-t border-line pt-5"><TranslatedText source={post.content} target={translationTarget(board,post,'content')} /></p>
      {post.mine === true && <div className={actions}>
        {!change.pending && <a className="action action-secondary" href={list.href('/' + postId + '/edit')}><Icon name="edit" size={16} />{t("comments.edit")}</a>}
        <Button danger disabled={change.pending} onClick={remove}><Icon name="trash" size={16} />{t("ownerboardpage.delete")}</Button>
      </div>}
      <FormError error={change.error} />
    </article>
    <Comments key={postId} postId={postId} name={account.displayName} api={board.api} disclosure={board.disclosure} storeId={board.storeId} />
  </>
}

/** 작성·수정 입력을 유지하며 필드 검증 후 저장한다. */
function PostForm({ name, list, post, board }) {
  const change = useChange({ redirect: true })
  const [localFields, setLocalFields] = useState({})
  const fields = { ...change.error?.fields, ...localFields }
  function submit(event) {
    event.preventDefault()
    const body = Object.fromEntries(new FormData(event.currentTarget))
    change.clear()
    const errors = validateBoardInput(body, false, board.categories)
    setLocalFields(errors)
    if (Object.keys(errors).length) return
    change.run(() => board.api.save(post?.id, body), saved => location.replace(list.href('/' + saved.id)))
  }
  return <form onSubmit={submit} className="panel board-editor">
    <h1 className="page-title flex items-center gap-2"><Icon name="edit" size={21} />{post ? t("ownerboardpage.editPost") : t("ownerboardpage.writePost")}</h1>
    <Disclosure name={name} {...board.disclosure} />
    <fieldset className="board-inputs" disabled={change.pending}>
      <label className="grid gap-1 text-sm font-semibold">{t("ownerboardpage.category")}<select className={fieldStyle} name="category" required defaultValue={post?.category ?? ''} aria-invalid={!!fields?.category}>
          <option value="">{t("ownerboardpage.selectCategory")}</option>
          {Object.entries(board.categories).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
        </select>
        <StatusMessage error>{fields?.category}</StatusMessage>
      </label>
      <TextField label={t("ownerboardpage.titleUpTo100Characters")} name="title" required defaultValue={post?.title} error={fields?.title} />
      <ContentField defaultValue={post?.content} error={fields?.content} />
      <FormError error={change.error} />
      <div className={actions}>
        {!change.pending && <a className="action action-secondary" href={list.href()}>{t("dialogs.cancel")}</a>}
        <Button type="submit">{change.pending ? t("ownerboardpage.saving") : t("ownerboardpage.savePost")}</Button>
      </div>
    </fieldset>
  </form>
}
