import { dialogHarness } from './support/dialogs.js'
﻿import assert from 'node:assert/strict'
import test, { after } from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'
import { stripText, validateBoardInput } from '../src/pages/board/board.js'

test('서버 strip 공백 범위와 코드 포인트 경계를 적용한다', () => {
  for (const [key, max] of [['title', 100], ['content', 5000]]) {
    const body = { category: 'INFO', title: '제목', content: '본문' }
    for (const value of ['가', '😀']) {
      assert.deepEqual(validateBoardInput({ ...body, [key]: '　' + value.repeat(max) + '\t' }), {})
      assert.ok(validateBoardInput({ ...body, [key]: value.repeat(max + 1) })[key])
    }
  }
  assert.deepEqual(validateBoardInput({ content: '😀'.repeat(500) }, true), {})
  assert.ok(validateBoardInput({ content: '😀'.repeat(501) }, true).content)
  assert.ok(validateBoardInput({ content: '\t\n\u001c　' }, true).content)
  for (const value of ['\u00a0', '\u2007', '\u202f', '\ufeff', '\u0085']) {
    assert.equal(stripText(value), value)
    assert.deepEqual(validateBoardInput({ content: value }, true), {})
  }
  assert.deepEqual(Object.keys(validateBoardInput({})), ['category', 'title', 'content'])
})

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/owner-posts' })
globalThis.window = dom.window
globalThis.document = window.document
globalThis.location = window.location
globalThis.history = window.history
globalThis.FormData = window.FormData
globalThis.IS_REACT_ACT_ENVIRONMENT = true
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} close() {} }
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
const dialogs = await dialogHarness(vite, window)
const { Comments } = await vite.ssrLoadModule('/src/pages/board/Comments.jsx')
const { OwnerBoardPage } = await vite.ssrLoadModule('/src/pages/board/OwnerBoardPage.jsx')
const { ownerBoard } = await vite.ssrLoadModule('/src/api/ownerBoardApi.js')
after(async () => { await vite.close(); window.close() })

test('이미 삭제된 댓글의 404는 해당 삭제 버튼 아래에 표시하고 입력 오류와 분리한다', async () => {
  const item = id => ({ id, mine: true, authorName: '점주', content: '댓글' + id, createdAt: '2026-12-16T00:00:00Z' })
  ownerBoard.comments = async () => ({ items: [item(1), item(2)], page: 0, size: 20, totalElements: 2 })
  ownerBoard.removeComment = async () => { throw Object.assign(new Error('이미 삭제된 댓글입니다.'), { status: 404 }) }
  const root = createRoot(document.getElementById('root'))
  await act(async () => root.render(dialogs.wrap(React.createElement(Comments, { postId: 1, name: '점주' }))))
  const entries = document.querySelectorAll('li')
  await act(async () => [...entries[0].querySelectorAll('button')].find(b => b.textContent === '댓글 삭제').click())
  await dialogs.accept()
  assert.match(entries[0].textContent, /이미 삭제된 댓글/)
  assert.doesNotMatch(entries[1].textContent, /이미 삭제된 댓글/)
  assert.doesNotMatch(document.querySelector('form').textContent, /이미 삭제된 댓글/)
  await act(async () => [...entries[1].querySelectorAll('button')].find(b => b.textContent === '수정').click())
  assert.doesNotMatch(document.body.textContent, /이미 삭제된 댓글/)
  const form = entries[1].querySelector('form')
  const textarea = form.querySelector('textarea')
  assert.equal(textarea.required, true)
  textarea.value = ' '.repeat(3)
  await act(async () => form.dispatchEvent(new window.Event('submit', { bubbles: true, cancelable: true })))
  assert.match(form.textContent, /공백이 아닌/)
  assert.equal(textarea.value, '   ')
  textarea.value = '내용'
  ownerBoard.saveComment = async () => { throw Object.assign(new Error('저장 실패'), { fields: { content: '서버 필드 오류' } }) }
  await act(async () => form.dispatchEvent(new window.Event('submit', { bubbles: true, cancelable: true })))
  assert.match(form.textContent, /서버 필드 오류/)
  assert.equal(textarea.value, '내용')
  await act(async () => root.unmount())
})

test('두 게시판의 공유 댓글 컴포넌트는 등록 후 서버 상한까지만 조회한다', async () => {
    const pages = []
    let saved = false
    const api = {
      comments: async (_postId, page) => {
        pages.push(page)
        return { items: [], page, size: 20, totalElements: saved ? 429496741 : 0 }
      },
      saveComment: async () => { saved = true },
    }
    const root = createRoot(document.getElementById('root'))
    await act(async () => root.render(React.createElement(Comments, { postId: 1, name: '점주', api })))
    const form = document.querySelector('form')
    const textarea = form.querySelector('textarea')
    await act(async () => {
      Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value').set.call(textarea, '새 댓글')
      textarea.dispatchEvent(new window.Event('input', { bubbles: true }))
    })
    await act(async () => form.dispatchEvent(new window.Event('submit', { bubbles: true, cancelable: true })))
    assert.equal(saved, true)
    assert.deepEqual(pages, [0, 0, 21474836])
    await act(async () => root.unmount())
})

test('게시글 삭제 후 복귀한 목록은 현재 URL과 상세 링크를 같은 유효 페이지로 보정한다', async t => {
  history.replaceState(null, '', '/owner-posts?page=4&size=20&title=stock')
  const calls = []
  const board = {
    base: '/owner-posts', title: '점주 게시판', categories: { INFO: '정보 공유' },
    api: { list: async query => {
      calls.push(query)
      const page = Number(new URLSearchParams(query).get('page'))
      const items = page === 1 ? [{
        id: 9, title: 'stock 기록', authorName: '점주', category: 'INFO', createdAt: '2026-12-16T00:00:00Z',
      }] : []
      return { items, page, size: 20, totalElements: 21 }
    } },
  }
  const root = createRoot(document.getElementById('root'))
  t.after(() => act(async () => root.unmount()))
  await act(async () => root.render(React.createElement(OwnerBoardPage, {
    account: { role: 'OWNER' }, boardRoute: { screen: 'list' }, board,
  })))
  assert.deepEqual(calls, ['page=4&size=20&title=stock', 'page=1&size=20&title=stock'])
  assert.equal(location.search, '?page=1&size=20&title=stock')
  assert.equal(document.querySelector('.board-rows a').getAttribute('href'), '/owner-posts/9?page=1&size=20&title=stock')
})
