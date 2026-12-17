import { useCallback, useEffect, useState } from 'react'
import { ownerBoard } from '../../api/ownerBoardApi.js'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { categories, lastPage, listContext, validateBoardInput } from './board.js'
import { actions, Author, ContentField, Disclosure, fieldStyle, Pager, primaryLink, useChange, useRead } from './BoardControls.jsx'
import { Comments } from './Comments.jsx'

const ownerContext = { api: ownerBoard, categories, base: '/owner-posts', title: '점주 게시판', requireOwner: true }

/** 게시판 문맥의 API·말머리·공개 범위를 사용하고 경로에 맞는 글·댓글 화면을 표시한다. */
export function OwnerBoardPage({ account, boardRoute, board = ownerContext }) {
  if (board.requireOwner && account.role !== 'OWNER') return <Denied account={account} />
  const list = listContext(location.search, board.base)
  return <section className="space-y-5 [overflow-wrap:anywhere]">
    {boardRoute.screen === 'list' ? <PostList list={list} board={board} /> : <>
      <a className="inline-block text-sm font-semibold text-[#204d35]" href={list.href()}>← {board.title} 목록</a>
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
  const load = useCallback(signal => ownerBoard.list(list.query, { signal }), [list.query, board.api])
  const { data, status } = useRead(load)
  const correction = data && data.page > lastPage(data) ? list.href('', lastPage(data)) : null
  useEffect(() => {
    if (correction) location.replace(correction)
  }, [correction])

  function search(event) {
    event.preventDefault()
    const keyword = new FormData(event.currentTarget).get('keyword').trim()
    if ([...keyword].length > 100) return setError('검색어는 100자까지 입력해 주세요.')
    location.assign(listContext(new URLSearchParams({ [field]: keyword }), board.base).href())
  }

  return <>
    <div className="flex items-center justify-between">
      <h1 className="page-title">{board.title}</h1>
      <a href={list.href('/new')} className={primaryLink}>글쓰기</a>
    </div>
    <div className="panel">
      <form onSubmit={search} className="grid grid-cols-[1fr_auto] gap-2 sm:grid-cols-[auto_1fr_auto]">
        <select aria-label="검색 조건" className={fieldStyle + ' col-span-2 sm:col-span-1'} value={field} onChange={e => setField(e.target.value)}>
          <option value="title">제목 포함</option><option value="authorName">작성자 일치</option>
        </select>
        <input className={fieldStyle} aria-label="검색어" name="keyword" defaultValue={list.keyword}
          placeholder={field === 'title' ? '제목 검색' : '정확한 작성자 이름'} />
        <Button type="submit" secondary>검색</Button>
      </form>
      <StatusMessage error>{error}</StatusMessage>
      {status}
      {data && !correction && <>
        <p className="text-sm text-[#536759]">전체 {data.totalElements}건 · 최신순</p>
        {!data.items.length && <StatusMessage>{list.keyword ? '검색 결과가 없습니다.' : '아직 등록된 글이 없습니다.'}</StatusMessage>}
        <ul className="divide-y divide-[#dce4dc]">
          {data.items.map(item => <li key={item.id}>
            <a href={list.href('/' + item.id)} className="grid items-center gap-2 py-4 sm:grid-cols-[6rem_1fr_auto]">
              <Category post={item} categories={board.categories} /><strong className="whitespace-pre-wrap">{item.title}</strong>
              <Author item={item} />
            </a>
          </li>)}
        </ul>
        {data.items.length > 0 && <Pager data={data} move={page => location.assign(list.href('', page))} />}
      </>}
    </div>
  </>
}

/** 말머리의 한국어 이름을 표시한다. */
function Category({ post, categories }) {
  return <span className="w-fit rounded-md bg-[#e8f2e8] px-2 py-1 text-xs font-bold text-[#204d35]">{categories[post.category]}</span>
}

/** 글 상세와 본인 변경 메뉴 및 댓글을 제공한다. */
function Post({ postId, screen, list, account, board }) {
  const load = useCallback(signal => board.api.detail(postId, { signal }), [postId, board.api])
  const { data: post, status } = useRead(load)
  const change = useChange({ redirect: true })
  if (!post) return status
  if (screen === 'edit') return post.mine === true
    ? <PostForm post={post} list={list} name={account.displayName} board={board} /> : <Denied account={account} />

  function remove() {
    if (window.confirm('글을 삭제하면 댓글도 함께 사라집니다. 삭제할까요?')) {
      change.run(() => board.api.remove(postId), () => location.replace(list.href()))
    }
  }
  return <>
    <article className="panel">
      <Category post={post} categories={board.categories} />
      <h1 className="page-title whitespace-pre-wrap">{post.title}</h1>
      <Author item={post} />
      <p className="whitespace-pre-wrap border-t border-[#dce4dc] pt-5 leading-7">{post.content}</p>
      {post.mine === true && <div className={actions}>
        <a href={list.href('/' + postId + '/edit')}>수정</a>
        <Button secondary disabled={change.pending} onClick={remove}>삭제</Button>
      </div>}
      <FormError error={change.error} />
    </article>
    <Comments key={postId} postId={postId} name={account.displayName} api={board.api} disclosure={board.disclosure} />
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
  return <form onSubmit={submit} className="panel">
    <h1 className="page-title">{post ? '글 수정' : '글 작성'}</h1>
    <Disclosure name={name} {...board.disclosure} />
    <fieldset className="grid min-w-0 gap-5" disabled={change.pending}>
      <label className="grid gap-1 text-sm font-semibold">말머리
        <select className={fieldStyle} name="category" required defaultValue={post?.category ?? ''} aria-invalid={!!fields?.category}>
          <option value="">말머리 선택</option>
          {Object.entries(board.categories).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
        </select>
        <StatusMessage error>{fields?.category}</StatusMessage>
      </label>
      <TextField label="제목 (최대 100자)" name="title" required defaultValue={post?.title} error={fields?.title} />
      <ContentField defaultValue={post?.content} error={fields?.content} />
      <FormError error={change.error} />
      <div className={actions}><a href={list.href()}>취소</a><Button type="submit">글 저장</Button></div>
    </fieldset>
  </form>
}
