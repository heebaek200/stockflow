import assert from 'node:assert/strict'
import test, { after } from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'
import { renderToStaticMarkup } from 'react-dom/server'
import { routes } from '../src/app/routes.js'
import { lastPage, listContext } from '../src/pages/board/board.js'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/owner-posts' })
globalThis.window = dom.window
globalThis.document = window.document
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
const { AppLayout } = await vite.ssrLoadModule('/src/components/layout/AppLayout.jsx')
const { useRead, useChange, Author, Pager } = await vite.ssrLoadModule('/src/pages/board/BoardControls.jsx')
after(async () => {
  await vite.close()
  window.close()
})

test('점포와 이용권 없이 점주에게만 계정 메뉴를 표시한다', () => {
  for (const role of ['STAFF', 'OWNER']) {
    const html = renderToStaticMarkup(React.createElement(AppLayout, {
      path: '/stores', account: { role, entitlementActive: false },
    }))
    assert.equal(html.includes('href="/owner-posts"'), role === 'OWNER')
  }
  for (const suffix of ['', '/new', '/21', '/21/edit']) {
    const path = '/owner-posts' + suffix
    assert.ok(routes.resolveBoardRoute(path))
    assert.equal(routes.storeAccessPath(path, null), path)
  }
  assert.equal(routes.resolveBoardRoute('/owner-posts/new/edit'), undefined)
  assert.equal(routes.resolveBoardRoute('/owner-posts/0'), undefined)
  assert.equal(routes.resolveBoardRoute('/owner-posts/9223372036854775807/edit').postId, '9223372036854775807')
})

test('복귀 주소에는 한 가지 검색 조건과 현재 페이지만 유지한다', () => {
  const list = listContext('?page=2&title=test&authorName=%20A%25_%20&storeId=3')
  assert.equal(list.href('/19/edit'), '/owner-posts/19/edit?page=2&size=20&authorName=A%25_')
  assert.equal(list.href('', 0), '/owner-posts?page=0&size=20&authorName=A%25_')
  assert.equal(listContext('?page=-1&title=+++').query, 'page=0&size=20')
  assert.deepEqual([0, 1, 20, 21, 40].map(totalElements => lastPage({ totalElements, size: 20 })), [0, 0, 0, 1, 1])
})

test('게시판과 댓글의 마지막 페이지 및 다음 버튼은 서버 상한을 지킨다', () => {
  const totalElements = 429496741
  assert.equal(lastPage({ totalElements, size: 20 }), 21474836)
  for (const [page, disabled] of [[21474835, false], [21474836, true]]) {
    const html = renderToStaticMarkup(React.createElement(Pager, {
      data: { page, size: 20, totalElements }, move: () => {},
    }))
    const nextButton = html.match(/<button[^>]*>다음<\/button>/)?.[0]
    assert.ok(nextButton)
    assert.equal(/\sdisabled(?:=|\s|>)/.test(nextButton), disabled)
  }
})

test('공개 이름의 HTML을 일반 텍스트로 출력한다', () => {
  const html = renderToStaticMarkup(React.createElement(Author, {
    item: { authorName: '<b>점주</b>', createdAt: '2026-12-15T15:00:00Z' },
  }))
  assert.match(html, /&lt;b&gt;점주&lt;\/b&gt;/)
})

test('이전 조회 응답과 화면 이탈 후 변경 결과를 버리고 중복 제출을 막는다', async () => {
  const target = document.getElementById('root')
  const root = createRoot(target)
  let change, resolveOld, resolveSave
  function Screen({ load }) {
    change = useChange()
    const { data, status } = useRead(load)
    return data ?? status
  }
  const render = load => act(async () => root.render(React.createElement(Screen, { load })))
  await render(() => new Promise(resolve => { resolveOld = resolve }))
  await render(async () => '새 결과')
  await act(async () => resolveOld('늦은 결과'))
  assert.equal(target.textContent, '새 결과')
  let requests = 0, completed = 0
  const send = () => new Promise(resolve => { requests++; resolveSave = resolve })
  const success = () => { completed++ }
  await act(async () => {
    void change.run(send, success)
    void change.run(send, success)
  })
  assert.equal(requests, 1)
  await act(async () => root.unmount())
  await act(async () => resolveSave())
  assert.equal(completed, 0)
})

test('글 저장 실패 후에는 재시도하고 성공 후 화면 이동 중에는 중복 제출을 막는다', async () => {
  const root = createRoot(document.getElementById('root'))
  let change
  function Form() {
    change = useChange({ redirect: true })
    return null
  }
  await act(async () => root.render(React.createElement(Form)))
  let saved = 0
  const complete = () => { saved++ }
  await act(async () => change.run(async () => { throw new Error('입력 오류') }, complete))
  assert.equal(change.pending, false)
  assert.equal(change.error.message, '입력 오류')
  await act(async () => change.run(async () => ({}), complete))
  await act(async () => change.run(async () => ({}), complete))
  assert.equal(saved, 1)
  assert.equal(change.pending, true)
  await act(async () => root.unmount())
})
