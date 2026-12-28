import { dialogHarness } from './support/dialogs.js'
import assert from 'node:assert/strict'
import test, { after } from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'
import { routes } from '../src/app/routes.js'
import { listContext, validateBoardInput } from '../src/pages/board/board.js'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores/21/handover-posts' })
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage', 'FormData']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? dom.window : dom.window[name] })
}
Object.defineProperty(globalThis, 'navigator', { configurable: true, value: {
  userAgent: window.navigator.userAgent, locks: { request: (_key, callback) => callback() },
} })
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} close() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true
const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom' })
const dialogs = await dialogHarness(vite, window)
const { App } = await vite.ssrLoadModule('/src/app/App.jsx')
const { signIn, signOut } = await vite.ssrLoadModule('/src/auth/session.js')
const { createHandoverBoard } = await vite.ssrLoadModule('/src/api/handoverBoardApi.js')
const target = document.getElementById('root')
const account = { accountId: 7, role: 'STAFF', displayName: '같은 이름', entitlementActive: true,
  staffContext: { storeId: 21, storeName: '테스트 가게', canViewDashboard: false } }
const post = { id: 1, title: '이전 글', category: 'GENERAL', content: '<b>본문</b>\n다음 줄',
  authorName: '같은 이름', authorRole: 'STAFF', mine: true, canDelete: true, createdAt: '2026-12-16T00:00:00Z' }
const ok = data => Response.json({ data })
const fail = (code, status = 403) => Response.json({ code, message: code }, { status })
const button = name => [...target.querySelectorAll('button')].find(el => el.textContent === name)
const deferred = () => {
  let resolve
  const promise = new Promise(done => { resolve = done })
  return { promise, resolve }
}
after(async () => { await vite.close(); window.close() })

async function mount(t, { path = '/stores/21/handover-posts', role = 'STAFF', request, dashboard = false } = {}) {
  let current = role === 'STAFF' ? structuredClone(account) : {
    accountId: 7, role, displayName: '점주', entitlementActive: false, ownerContext: { activeStoreIds: [21, 22] },
  }
  if (role === 'STAFF') current.staffContext.canViewDashboard = dashboard
  const calls = []
  history.replaceState(null, '', path)
  localStorage.setItem('stockflow.selected-store.7', '21')
  t.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    calls.push({ url, method: options.method ?? 'GET', body: options.body })
    if (url.endsWith('/login')) {
      const payload = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
      return ok({ accessToken: 'test.' + payload + '.test', expiresIn: 900 })
    }
    if (url === '/api/auth/logout') return new Response(null, { status: 204 })
    if (url === '/api/auth/me') return typeof current === 'function' ? current() : current instanceof Response ? current.clone() : ok(current)
    if (/^\/api\/stores\/\d+$/.test(url)) return ok({ id: url.endsWith('22') ? 22 : 21, name: url.endsWith('22') ? '새 가게' : '테스트 가게' })
    if (request) {
      const result = request(url, options)
      if (result) return result
    }
    if (/handover-posts\?/.test(url)) return ok({ items: [post], page: 0, size: 20, totalElements: 1 })
    if (url.endsWith('/comments?page=0&size=20')) return ok({ items: [], page: 0, size: 20, totalElements: 0 })
    if (url.endsWith('/handover-posts/1')) return ok(post)
    throw new Error('예상 밖 요청 ' + url)
  })
  await signIn(role === 'STAFF' ? 'staff' : 'owner', {})
  let root = createRoot(target)
  const renderApp = () => act(async () => root.render(dialogs.wrap(React.createElement(App))))
  await renderApp()
  t.after(async () => { await act(async () => root.unmount()) })
  return {
    calls,
    setAccount: value => { current = value },
    render: async path => {
      history.replaceState(null, '', path)
      await renderApp()
    },
    renderFresh: async path => {
      history.replaceState(null, '', path)
      await act(async () => root.unmount())
      root = createRoot(target)
      await renderApp()
    },
  }
}

test('인수인계 경로와 점포별 복귀 주소 및 말머리를 검증한다', () => {
  for (const suffix of ['', '/new', '/3', '/3/edit']) {
    assert.equal(routes.resolveStoreRoute('/stores/21/handover-posts' + suffix).screen, 'handover')
  }
  assert.equal(routes.resolveHandoverRoute('/stores/21/handover-posts/new/edit'), undefined)
  assert.equal(routes.ownerAccessPath('/stores/21/handover-posts', account), '/stores/21/handover-posts')
  assert.match(listContext('?page=2&title=재고', routes.storeHandover(21)).href('/new'), /^\/stores\/21\/handover-posts\/new\?page=2/)
  assert.deepEqual(validateBoardInput({ category: 'INVENTORY', title: '제목', content: '본문' }, false, { INVENTORY: '재고' }), {})
})

test('로그아웃 뒤 미등록 경로는 404를 유지하고 보호 경로만 만료 안내 없이 로그인으로 이동한다', async t => {
  const env = await mount(t, { role: 'OWNER' })
  await act(async () => signOut())
  const afterLogout = env.calls.length
  for (const path of ['/bad-path', '/stores/21/recommendations/bad', '/owner-posts/new/edit']) {
    await env.renderFresh(path)
    assert.equal(location.pathname, path)
    assert.match(target.textContent, /화면을 찾을 수 없음/)
  }
  for (const path of ['/billing/return', '/billing/return/bad', '/stores/21/handover-posts/1/edit',
    '/stores/21/receipts', '/stores/21/recommendations/history', '/owner-posts/1', '/account']) {
    await env.renderFresh(path)
    assert.equal(location.pathname, '/login', path)
    assert.doesNotMatch(target.textContent, /인증이 만료/)
  }
  assert.deepEqual(env.calls.slice(afterLogout), [])
})

test('로그인 상태에서 잘못된 결제 반환 주소는 결제 반환 오류를 표시한다', async t => {
  await mount(t, { role: 'OWNER', path: '/billing/return/bad' })

  assert.match(target.textContent, /결제 반환 주소가 올바르지 않습니다/)
})

test('로그인 상태에서 일반 미등록 주소는 404를 표시한다', async t => {
  await mount(t, { role: 'OWNER', path: '/bad-path' })

  assert.match(target.textContent, /화면을 찾을 수 없음/)
})

test('점원 직접 진입은 현재 계정 점포명만 사용하고 상세 API를 호출하지 않는다', async t => {
  const env = await mount(t)
  assert.match(target.textContent, /테스트 가게/)
  assert.match(target.textContent, /이전 글/)
  assert.equal(env.calls.some(c => /^\/api\/stores\/\d+$/.test(c.url)), false)
})

test('두 게시판 새 글은 기본 말머리를 선택하고 수정 화면은 저장된 말머리를 유지한다', async t => {
  const env = await mount(t, { role: 'OWNER', path: '/owner-posts/new', request: url => {
    if (url === '/api/owner-posts/1') return ok({ ...post, category: 'QUESTION', mine: true })
    if (url === '/api/stores/21/handover-posts/1') return ok({ ...post, category: 'FACILITY', mine: true })
  } })
  assert.equal(target.querySelector('select[name=category]').value, 'FREE')
  await env.render('/owner-posts/1/edit')
  assert.equal(target.querySelector('select[name=category]').value, 'QUESTION')
  await env.render('/stores/21/handover-posts/new')
  assert.equal(target.querySelector('select[name=category]').value, 'GENERAL')
  await env.render('/stores/21/handover-posts/1/edit')
  assert.equal(target.querySelector('select[name=category]').value, 'FACILITY')
})

test('이용권이 없는 점주도 점포명 확인 후 작성 폼에 진입한다', async t => {
  const env = await mount(t, { role: 'OWNER', path: '/stores/21/handover-posts/new' })
  assert.match(target.textContent, /테스트 가게/)
  assert.match(target.textContent, /해당|점포 구성원/)
  assert.equal(target.querySelector('select[name=category]').required, true)
  assert.equal(target.querySelector('input[name=title]').required, true)
  assert.equal(target.querySelector('textarea').required, true)
  assert.equal(env.calls.filter(c => c.url === '/api/stores/21').length, 1)
})

test('타 점포 직접 접근에서는 점포명과 게시글을 노출하지 않는다', async t => {
  const env = await mount(t, { path: '/stores/22/handover-posts' })
  assert.match(target.textContent, /권한 없음/)
  assert.doesNotMatch(target.textContent, /테스트 가게|이전 글/)
  assert.equal(env.calls.some(c => c.url.includes('/handover-posts')), false)
})

test('이용권 만료 오류가 나면 기존 내용 제거 후 현재 계정으로 만료 안내를 구분한다', async t => {
  let blocked = false
  const env = await mount(t, { path: '/stores/21/handover-posts/1',
    request: (url, options) => blocked && options.method === 'POST' ? fail('ACCESS_DENIED') : undefined })
  env.setAccount({ ...account, entitlementActive: false, staffContext: { ...account.staffContext, storeName: null } })
  blocked = true
  await act(async () => {
    const textarea = target.querySelector('textarea')
    Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value').set.call(textarea, '댓글')
    textarea.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
  await act(async () => target.querySelector('form').dispatchEvent(new window.Event('submit', { bubbles: true, cancelable: true })))
  assert.match(target.textContent, /이용권 확인 필요/)
  assert.doesNotMatch(target.textContent, /테스트 가게|이전 글|본문/)
  assert.ok(env.calls.filter(c => c.url === '/api/auth/me').length >= 3)
})

test('배정 회수 시 재조회 403을 권한 오류로 표시하고 기존 정보를 제거한다', async t => {
  let blocked = false
  const env = await mount(t, { path: '/stores/21/handover-posts/1',
    request: (url, options) => blocked && options.method === 'DELETE' ? fail('ACCESS_DENIED') : undefined })
  env.setAccount(fail('ACCESS_DENIED'))
  blocked = true
  await act(async () => button('삭제').click())
  await dialogs.accept()
  assert.match(target.textContent, /권한 없음/)
  assert.doesNotMatch(target.textContent, /테스트 가게|이전 글/)
})

test('점주는 타인 글과 댓글을 삭제할 수 있고 취소 시에는 삭제하지 않는다', async t => {
  let removed = false
  const env = await mount(t, { role: 'OWNER', path: '/stores/21/handover-posts/1',
    request(url, options) {
      if (url.endsWith('/handover-posts/1')) return ok({ ...post, mine: false, canDelete: true })
      if (url.endsWith('/comments/2') && options.method === 'DELETE') {
        removed = true
        return new Response(null, { status: 204 })
      }
      if (url.includes('/comments?')) return ok({
        items: removed ? [] : [{ ...post, id: 2, mine: false, canDelete: true, content: '관리 대상 댓글' }],
        page: 0, size: 20, totalElements: removed ? 0 : 1,
      })
    },
  })
  assert.equal(target.querySelector('a[href*="/edit"]'), null)
  assert.equal(button('수정'), undefined)
  await act(async () => button('삭제').click())
  assert.match(document.querySelector('dialog[open]').textContent, /다른 작성자의 댓글도 함께/)
  await dialogs.accept('취소')
  assert.equal(env.calls.filter(call => call.method === 'DELETE').length, 0)
  await act(async () => button('댓글 삭제').click())
  await dialogs.accept()
  assert.equal(env.calls.filter(call => call.url.endsWith('/comments/2') && call.method === 'DELETE').length, 1)
  assert.doesNotMatch(target.textContent, /관리 대상 댓글/)
  assert.match(target.textContent, /이전 글/)
})

test('동명 점원은 이전 계정의 글과 댓글을 수정하거나 삭제할 수 없다', async t => {
  await mount(t, { path: '/stores/21/handover-posts/1', request(url) {
    const item = { ...post, mine: false, canDelete: false, authorName: '삭제된 점원' }
    if (url.endsWith('/handover-posts/1')) return ok(item)
    if (url.includes('/comments?')) return ok({ items: [item], page: 0, size: 20, totalElements: 1 })
  } })
  assert.equal(target.querySelector('a[href*="/edit"]'), null)
  for (const label of ['삭제', '수정', '댓글 삭제']) assert.equal(button(label), undefined)
})

test('점포 전환 뒤 늦게 도착한 이전 목록은 표시하지 않는다', async t => {
  const late = deferred()
  const env = await mount(t, { role: 'OWNER', request: url => url.startsWith('/api/stores/21/handover-posts?') ? late.promise : undefined })
  localStorage.setItem('stockflow.selected-store.7', '22')
  await env.render('/stores/22/handover-posts')
  await act(async () => late.resolve(ok({ items: [{ ...post, title: '폐기할 글' }], page: 0, size: 20, totalElements: 1 })))
  assert.match(target.textContent, /새 가게/)
  assert.doesNotMatch(target.textContent, /테스트 가게|폐기할 글/)
})

test('다른 탭의 점포 선택 변경은 편집 내용과 점포명을 즉시 제거한다', async t => {
  await mount(t, { role: 'OWNER', path: '/stores/21/handover-posts/1/edit' })
  localStorage.setItem('stockflow.selected-store.7', '22')
  await act(async () => window.dispatchEvent(new window.StorageEvent('storage', { key: 'stockflow.selected-store.7' })))
  assert.match(target.textContent, /권한 없음/)
  assert.equal(target.querySelector('textarea'), null)
  assert.doesNotMatch(target.textContent, /테스트 가게|이전 글/)
})

test('이전 점포 API 객체는 지연 응답과 이후 변경 요청을 차단한다', async t => {
  const env = await mount(t)
  let valid = true, requests = 0
  t.mock.method(globalThis, 'fetch', async () => { requests++; return ok({}) })
  const api = createHandoverBoard('21', () => { if (!valid) throw new Error('점포 전환') }, async () => {})
  valid = false
  await assert.rejects(api.save(1, {}), /점포 전환/)
  await assert.rejects(api.removeComment(1, 2), /점포 전환/)
  assert.equal(requests, 0)
  assert.ok(env.calls.length)
})

test('권한 재확인 응답을 기다리는 동안에도 이전 점포명과 본문은 제거한다', async t => {
  let blocked = false
  const late = deferred()
  const env = await mount(t, { path: '/stores/21/handover-posts/1',
    request: (url, options) => blocked && options.method === 'DELETE' ? fail('ACCESS_DENIED') : undefined })
  env.setAccount(() => late.promise)
  blocked = true
  await act(async () => button('삭제').click())
  await dialogs.accept()
  assert.match(target.textContent, /접근 상태를 확인/)
  assert.doesNotMatch(target.textContent, /테스트 가게|이전 글|본문/)
  await act(async () => late.resolve(fail('ACCESS_DENIED')))
  assert.match(target.textContent, /권한 없음/)
})

test('점원 업무 화면의 배정 회수 오류에도 이전 점포명은 표시하지 않는다', async t => {
  const env = await mount(t)
  env.setAccount(fail('ACCESS_DENIED'))
  await env.render('/stores/21/work')
  assert.match(target.textContent, /권한 없음/)
  assert.doesNotMatch(target.textContent, /테스트 가게/)
})

test('타 점포 업무 경로 거절 시 확인된 배정 점포 메뉴는 유지하고 점포명은 숨긴다', async t => {
  const env = await mount(t)
  await env.render('/stores/22/receipts')
  assert.match(target.textContent, /권한 없음/)
  assert.ok(target.querySelector('a[href="/stores/21/work"]'))
  assert.equal(target.querySelector('a[href="/stores/22/work"]'), null)
  assert.doesNotMatch(target.textContent, /테스트 가게/)
})

test('이미 전송한 조회의 늦은 응답도 점포 변경 후에는 반환하지 않는다', async t => {
  await mount(t)
  const late = deferred(), started = deferred()
  let valid = true
  t.mock.method(globalThis, 'fetch', () => { started.resolve(); return late.promise })
  const api = createHandoverBoard('21', () => { if (!valid) throw new Error('점포 전환') }, async () => {})
  const read = api.detail(1)
  await started.promise
  valid = false
  late.resolve(ok(post))
  await assert.rejects(read, /점포 전환/)
})

for (const dashboard of [false, true]) {
  for (const suffix of ['', '/new', '/1', '/1/edit']) {
    test(`타 점포 인수인계 복귀 메뉴 유지 ${dashboard ? '대시보드 허용' : '업무 전용'} ${suffix || '목록'}`, async t => {
      const env = await mount(t, { path: '/stores/22/handover-posts' + suffix, dashboard })
      assert.match(target.textContent, /권한 없음/)
      assert.ok(target.querySelector('a[href="/stores/21/work"]'))
      assert.ok(target.querySelector('a[href="/stores/21/handover-posts"]'))
      assert.equal(!!target.querySelector('a[href="/stores/21/dashboard"]'), dashboard)
      assert.equal(target.querySelector('a[href="/stores/22/handover-posts"]'), null)
      assert.doesNotMatch(target.textContent, /테스트 가게|이전 글|본문/)
      assert.equal(env.calls.some(c => c.url.includes('/api/stores/22')), false)
    })
  }
}
for (const revoked of [false, true]) {
  for (const suffix of ['', '/new', '/1', '/1/edit']) {
    test(`인수인계 ${revoked ? '배정 회수' : '이용권 비활성'} 후 복귀 메뉴 제거 ${suffix || '목록'}`, async t => {
      const env = await mount(t)
      env.setAccount(revoked ? fail('ACCESS_DENIED')
        : { ...account, entitlementActive: false, staffContext: { ...account.staffContext, storeName: null } })
      await env.render('/stores/22/handover-posts' + suffix)
      assert.match(target.textContent, /권한 없음/)
      assert.equal(target.querySelector('a[href="/stores/21/work"]'), null)
      assert.equal(target.querySelector('a[href="/stores/21/handover-posts"]'), null)
      assert.doesNotMatch(target.textContent, /테스트 가게|이전 글|본문/)
    })
  }
}
test('이미 로그인된 문서의 새 업무 진입은 현재 계정을 다시 조회한다', async t => {
  const env = await mount(t)
  const previous = env.calls.filter(c => c.url === '/api/auth/me').length
  await env.render('/stores/21/handover-posts/new')
  assert.equal(env.calls.filter(c => c.url === '/api/auth/me').length - previous, 1)
})
test('게시판 ACCESS_DENIED 이후에는 현재 계정을 한 번 새로 조회한다', async t => {
  let blocked = false
  const env = await mount(t, { path: '/stores/21/handover-posts/1',
    request: (url, options) => blocked && options.method === 'DELETE' ? fail('ACCESS_DENIED') : undefined })
  const previous = env.calls.filter(c => c.url === '/api/auth/me').length
  env.setAccount(fail('ACCESS_DENIED'))
  blocked = true
  await act(async () => button('삭제').click())
  await dialogs.accept()
  assert.equal(env.calls.filter(c => c.url === '/api/auth/me').length - previous, 1)
  assert.match(target.textContent, /권한 없음/)
  assert.equal(target.querySelector('a[href="/stores/21/work"]'), null)
})
