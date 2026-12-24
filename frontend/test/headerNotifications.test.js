import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores' })
const { window } = dom
for (const name of ['window', 'document', 'location', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? window : window[name] })
}
globalThis.history = window.history
Object.defineProperty(globalThis, 'navigator', {
  configurable: true, value: { userAgent: window.navigator.userAgent, locks: { request: (_name, callback) => callback() } },
})
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true

const { createRoot } = await import('react-dom/client')
const vite = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
test.after(async () => { await vite.close(); window.close() })
const { AppLayout } = await vite.ssrLoadModule('/src/components/layout/AppLayout.jsx')
const { App } = await vite.ssrLoadModule('/src/app/App.jsx')
const { HeaderNotifications } = await vite.ssrLoadModule('/src/components/layout/HeaderNotifications.jsx')
const { getSelectedStoreId, markStoreSelected } = await vite.ssrLoadModule('/src/pages/stores/storeSelectionState.js')
const { signIn } = await vite.ssrLoadModule('/src/auth/session.js')

const bell = () => document.querySelector('button[aria-controls]')
const panel = () => document.getElementById(bell().getAttribute('aria-controls'))
const click = name => act(async () => {
  const button = [...panel().querySelectorAll('button')].find(element => element.textContent === name)
  assert.ok(button, `알림 버튼을 찾을 수 있어야 합니다. ${name}`)
  button.click()
})

async function mount(context, respond, navigate, { mockItemDetails = true } = {}) {
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/owners/login') return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
    if (url === '/api/auth/me') return Response.json({ data: { accountId: 1, role: 'OWNER' } })
    const itemPath = /^\/api\/stores\/\d+\/items\/(\d+)$/.exec(url)
    if (mockItemDetails && itemPath) {
      return itemPath[1] === '42'
        ? Response.json({ code: 'RESOURCE_NOT_FOUND' }, { status: 404 })
        : Response.json({ data: { id: Number(itemPath[1]), name: '사과' } })
    }
    return respond(url, options.method, options)
  })
  await signIn('owner', {})
  const root = createRoot(document.getElementById('root'))
  let mounted = true
  const unmount = async () => {
    if (!mounted) return
    mounted = false
    await act(async () => root.unmount())
  }
  context.after(unmount)
  const render = (role, notificationsAvailable) => act(async () => {
    const account = { role, accountId: 1 }
    const store = { id: 21, name: '해운대점' }
    root.render(navigate && role === 'OWNER' && notificationsAvailable !== false
      ? React.createElement(HeaderNotifications, { account, store, navigate })
      : React.createElement(AppLayout, { path: '/stores', account, store, notificationsAvailable }))
  })
  render.unmount = unmount
  return render
}

test('헤더 제거 시 진행 중인 알림 조회를 취소한다', async context => {
  let signal
  let finish
  const render = await mount(context, (_path, method, options) => {
    assert.equal(method, 'GET')
    signal = options.signal
    return new Promise(resolve => { finish = resolve })
  })
  await render('OWNER')
  assert.ok(signal)
  assert.equal(signal.aborted, false)
  await render.unmount()
  assert.equal(signal.aborted, true)
  finish(Response.json({ data: { page: 0, size: 20, totalElements: 0, unreadCount: 0, items: [] } }))
})

test('점주 헤더는 전체 건수를 표시하고 읽음 성공 뒤 현재 페이지를 다시 조회한다', async context => {
  const calls = []
  const unread = new Set([1, 2])
  const render = await mount(context, (path, method) => {
    calls.push([method, path])
    if (method === 'PATCH') {
      if (path.endsWith('/read-all')) unread.clear()
      else unread.delete(2)
      return Response.json({ data: { unreadCount: unread.size } })
    }
    const page = Number(new URL(path, location.href).searchParams.get('page'))
    const id = page + 1
    const notifiedAt = '2026-12-16T00:00:00Z'
    return Response.json({ data: { page, size: 20, totalElements: 21, unreadCount: unread.size, items: [{
      id, storeId: 21, itemId: id, type: id === 1 ? 'STOCK_SHORTAGE' : 'STOCK_EXCESS',
      notifiedAt, readAt: unread.has(id) ? null : notifiedAt,
    }] } })
  })

  await render('OWNER')
  assert.equal(bell().textContent, '2')
  assert.equal(panel().hidden, true)
  await act(async () => bell().click())
  assert.equal(location.pathname, '/stores')
  assert.match(panel().textContent, /재고 부족.*해운대점 · 사과/)
  await click('다음')
  assert.match(panel().textContent, /재고 과잉/)
  await click('읽음 처리')
  assert.equal(bell().textContent, '1')
  assert.doesNotMatch(panel().textContent, /읽음 처리/)
  await click('전체 읽음')
  assert.equal(bell().textContent, '')
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 0건')
  assert.match(panel().querySelector('li').textContent, /재고 과잉.*읽음/)
  assert.deepEqual(calls, [
    ['GET', '/api/notifications?page=0&size=20'],
    ['GET', '/api/notifications?page=0&size=20'],
    ['GET', '/api/notifications?page=1&size=20'],
    ['PATCH', '/api/notifications/2/read'],
    ['GET', '/api/notifications?page=1&size=20'],
    ['PATCH', '/api/notifications/read-all'],
    ['GET', '/api/notifications?page=1&size=20'],
  ])
  await render('STAFF')
  assert.equal(bell(), null)
  assert.equal(calls.length, 7)
})

test('실패한 최초 조회는 건수를 표시하지 않고 재시도 성공 후 빈 목록을 표시한다', async context => {
  let attempts = 0
  const render = await mount(context, () => {
    attempts++
    if (attempts === 1) return Response.json({ status: 403, code: 'ACCESS_DENIED', message: '접근할 권한이 없습니다.', data: null, errors: [], traceId: 'test' }, { status: 403 })
    return Response.json({ data: { items: [], page: 0, size: 20, totalElements: 0, unreadCount: 0 } })
  })
  await render('STAFF')
  await render('OWNER', false)
  assert.equal(bell(), null)
  assert.equal(attempts, 0)
  await render('OWNER')
  assert.equal(bell().getAttribute('aria-label'), '알림')
  await act(async () => bell().click())
  assert.match(panel().textContent, /알림을 불러오지 못했습니다/)
  assert.doesNotMatch(panel().textContent, /표시할 알림이 없습니다/)
  await click('다시 시도')
  assert.match(panel().textContent, /표시할 알림이 없습니다/)
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 0건')
  await act(async () => {
    bell().focus()
    bell().dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
  })
  assert.equal(panel().hidden, true)
  assert.equal(document.activeElement, bell())
})

test('다른 점포의 재고 알림은 서버 확인 후 이동하고, 거절되면 기존 점포 선택을 보존한다', async context => {
  const moves = []
  const visitedStores = []
  const notifiedAt = '2026-12-16T00:00:00Z'
  const unread = new Set([1, 2, 3])
  const calls = []
  const render = await mount(context, (path, method) => {
    calls.push([method, path])
    if (path.startsWith('/api/notifications?')) return Response.json({ data: {
      page: 0, size: 20, totalElements: 3, unreadCount: unread.size,
      items: [
        { id: 1, type: 'STOCK_EXCESS', storeId: 22, itemId: 41, notifiedAt, readAt: unread.has(1) ? null : notifiedAt },
        { id: 2, type: 'STOCK_SHORTAGE', storeId: 23, itemId: 42, notifiedAt, readAt: unread.has(2) ? null : notifiedAt },
        { id: 3, type: 'ENTITLEMENT_EXPIRY', storeId: null, itemId: null, notifiedAt, readAt: unread.has(3) ? null : notifiedAt },
      ],
    } })
    if (method === 'PATCH' && path === '/api/notifications/1/read') {
      unread.delete(1)
      return Response.json({ data: { unreadCount: unread.size } })
    }
    assert.equal(method, 'GET')
    visitedStores.push(path)
    switch (path) {
      case '/api/stores/22': return Response.json({ data: { id: 22, name: '광안점' } })
      case '/api/stores/23': return Response.json({ status: 403, code: 'ACCESS_DENIED', message: '접근할 권한이 없습니다.', data: null, errors: [], traceId: 'test' }, { status: 403 })
      default: throw new Error(`예상하지 않은 요청 ${path}`)
    }
  }, path => moves.push([path, getSelectedStoreId(1)]))

  markStoreSelected(1, 21)
  await render('OWNER')
  await act(async () => bell().click())
  assert.ok([...panel().querySelectorAll('button')].some(button => button.textContent === '이용권 만료 예정'))
  assert.match(panel().textContent, /광안점 · 사과/)
  assert.match(panel().textContent, /점포 이름 확인 불가 · 품목 이름 확인 불가/)
  assert.doesNotMatch(panel().textContent, /점포 (22|23)|품목 (41|42)/)
  visitedStores.length = 0
  await click('재고 부족')
  assert.match(panel().querySelector('[role=alert]').textContent, /접근할 권한이 없습니다/)
  assert.equal(getSelectedStoreId(1), '21')
  assert.equal(unread.has(2), true)
  assert.deepEqual(moves, [])
  await click('재고 과잉')
  assert.deepEqual(visitedStores.slice(0, 2), ['/api/stores/23', '/api/stores/22'])
  assert.deepEqual(moves, [['/stores/22/items', '22']])
  assert.equal(bell().textContent, '2')
  await act(async () => bell().click())
  await act(async () => bell().click())
  assert.match(panel().querySelector('[data-type="STOCK_EXCESS"]').textContent, /읽음/)
  assert.deepEqual(calls.filter(([, path]) => path.includes('/read')), [['PATCH', '/api/notifications/1/read']])
})

test('실제 App의 점포 접근 검사 아래 다른 점포 알림 읽음 요청을 먼저 보낸다', async context => {
  const calls = []
  const notifiedAt = '2026-12-16T00:00:00Z'
  let readAt = null
  let unreadCount = 1
  const root = createRoot(document.getElementById('root'))
  context.after(async () => act(async () => root.unmount()))
  context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    const method = options.method ?? 'GET'
    calls.push([method, url])
    if (url === '/api/auth/owners/login') {
      const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
      return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
    }
    if (url === '/api/auth/me') return Response.json({ data: { accountId: 1, role: 'OWNER' } })
    if (url === '/api/stores/21' || url === '/api/stores/22') {
      return Response.json({ data: { id: Number(url.split('/').at(-1)), name: '테스트 점포' } })
    }
    if (url === '/api/stores/21/onboarding') return Response.json({ data: { steps: [] } })
    if (url === '/api/stores/22/items/41') return Response.json({ data: { id: 41, name: '사과' } })
    if (url.startsWith('/api/notifications?')) return Response.json({ data: {
      page: 0, size: 20, totalElements: 1, unreadCount,
      items: [{ id: 12, type: 'STOCK_SHORTAGE', storeId: 22, itemId: 41,
        notifiedAt, readAt }],
    } })
    if (method === 'PATCH' && url === '/api/notifications/12/read') {
      readAt = notifiedAt
      unreadCount = 0
      return Response.json({ data: { unreadCount } })
    }
    throw new Error(`예상하지 않은 요청 ${method} ${url}`)
  })
  await signIn('owner', {})
  markStoreSelected(1, 21)
  window.history.replaceState({}, '', '/stores/21/onboarding')
  await act(async () => root.render(React.createElement(App)))
  await act(async () => bell().click())
  await click('재고 부족')

  assert.ok(calls.some(([method, url]) => method === 'PATCH' && url === '/api/notifications/12/read'))
  assert.equal(unreadCount, 0)
  assert.equal(readAt, notifiedAt)
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 0건')
  assert.equal(getSelectedStoreId(1), '22')
})

test('읽음 요청 중 다른 탭에서 점포를 바꾸면 기존 선택을 보존하고 알림 이동을 취소한다', async context => {
  const readResponse = Promise.withResolvers()
  let readStarted = false
  const notifiedAt = '2026-12-16T00:00:00Z'
  const root = createRoot(document.getElementById('root'))
  context.after(async () => act(async () => root.unmount()))
  context.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    const method = options.method ?? 'GET'
    if (url === '/api/auth/owners/login') {
      const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
      return Response.json({ data: { accessToken: `test.${token}.test`, expiresIn: 900 } })
    }
    if (url === '/api/auth/me') return Response.json({ data: { accountId: 1, role: 'OWNER' } })
    if (/^\/api\/stores\/(21|22|23)$/.test(url)) {
      return Response.json({ data: { id: Number(url.split('/').at(-1)), name: '테스트 점포' } })
    }
    if (/^\/api\/stores\/(21|23)\/onboarding$/.test(url)) return Response.json({ data: { steps: [] } })
    if (url === '/api/stores/22/items/41') return Response.json({ data: { id: 41, name: '사과' } })
    if (url.startsWith('/api/notifications?')) return Response.json({ data: {
      page: 0, size: 20, totalElements: 1, unreadCount: 1,
      items: [{ id: 18, type: 'STOCK_SHORTAGE', storeId: 22, itemId: 41, notifiedAt, readAt: null }],
    } })
    if (method === 'PATCH' && url === '/api/notifications/18/read') {
      readStarted = true
      return readResponse.promise
    }
    throw new Error(`예상하지 않은 요청 ${method} ${url}`)
  })
  await signIn('owner', {})
  markStoreSelected(1, 21)
  window.history.replaceState({}, '', '/stores/21/onboarding')
  await act(async () => root.render(React.createElement(App)))
  await act(async () => bell().click())
  await click('재고 부족')
  assert.equal(readStarted, true)

  localStorage.setItem('stockflow.selected-store.1', '23')
  await act(async () => readResponse.resolve(Response.json({ data: { unreadCount: 0 } })))
  await act(async () => window.dispatchEvent(new window.StorageEvent('storage', {
    key: 'stockflow.selected-store.1', newValue: '23',
  })))

  assert.equal(getSelectedStoreId(1), '23')
})

test('읽음 처리에 실패해도 재고 화면으로 이동하며 미열람 수와 상태를 유지한다', async context => {
  const moves = []
  const notifiedAt = '2026-12-16T00:00:00Z'
  const render = await mount(context, (path, method) => {
    if (path.startsWith('/api/notifications?')) return Response.json({ data: {
      page: 0, size: 20, totalElements: 1, unreadCount: 1,
      items: [{ id: 8, type: 'STOCK_SHORTAGE', storeId: 21, itemId: 41, notifiedAt, readAt: null }],
    } })
    if (method === 'PATCH') return Response.json({ status: 500, code: 'INTERNAL_ERROR', message: '오류', errors: [], traceId: 'read-failed' }, { status: 500 })
    return Response.json({ data: { id: 21, name: '해운대점' } })
  }, path => moves.push(path))

  await render('OWNER')
  await act(async () => bell().click())
  await click('재고 부족')
  assert.deepEqual(moves, ['/stores/21/items'])
  assert.equal(bell().textContent, '1')
  assert.match(panel().querySelector('[data-type="STOCK_SHORTAGE"]').textContent, /읽음 처리/)
  assert.match(panel().querySelector('[role="alert"]').textContent, /읽음 처리하지 못했습니다/)
})

test('읽음 응답을 기다리다 패널을 닫으면 선택 점포와 화면 이동을 바꾸지 않는다', async context => {
  const moves = []
  const readResponse = Promise.withResolvers()
  let readStarted = false
  const notifiedAt = '2026-12-16T00:00:00Z'
  const render = await mount(context, (path, method) => {
    if (path.startsWith('/api/notifications?')) return Response.json({ data: {
      page: 0, size: 20, totalElements: 1, unreadCount: 1,
      items: [{ id: 13, type: 'STOCK_SHORTAGE', storeId: 22, itemId: null, notifiedAt, readAt: null }],
    } })
    if (method === 'PATCH') {
      readStarted = true
      return readResponse.promise
    }
    return Response.json({ data: { id: 22, name: '광안점' } })
  }, path => moves.push(path))

  markStoreSelected(1, 21)
  await render('OWNER')
  await act(async () => bell().click())
  await click('재고 부족')
  assert.equal(readStarted, true)
  await act(async () => bell().click())
  await act(async () => readResponse.resolve(Response.json({ data: { unreadCount: 0 } })))

  assert.equal(getSelectedStoreId(1), '21')
  assert.deepEqual(moves, [])
})

test('제목 읽음 처리가 패널을 닫은 뒤 성공해도 배지에 서버 미열람 수를 반영한다', async context => {
  const moves = []
  const readResponse = Promise.withResolvers()
  let readStarted = false
  const notifiedAt = '2026-12-16T00:00:00Z'
  const render = await mount(context, (path, method) => {
    if (path.startsWith('/api/notifications?')) return Response.json({ data: {
      page: 0, size: 20, totalElements: 1, unreadCount: 1,
      items: [{ id: 19, type: 'STOCK_SHORTAGE', storeId: 21, itemId: null, notifiedAt, readAt: null }],
    } })
    if (method === 'PATCH') {
      readStarted = true
      return readResponse.promise
    }
    return Response.json({ data: { id: 21, name: '해운대점' } })
  }, path => moves.push(path))

  markStoreSelected(1, 21)
  await render('OWNER')
  await act(async () => bell().click())
  await click('재고 부족')
  assert.equal(readStarted, true)
  await act(async () => bell().click())
  await act(async () => readResponse.resolve(Response.json({ data: { unreadCount: 0 } })))

  assert.deepEqual(moves, [])
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 0건')
})

test('패널을 다시 연 뒤 조회한 최신 미열람 수를 늦은 읽음 응답이 덮어쓰지 않는다', async context => {
  const readResponse = Promise.withResolvers()
  let listCalls = 0
  const notifiedAt = '2026-12-16T00:00:00Z'
  const render = await mount(context, (path, method) => {
    if (path.startsWith('/api/notifications?')) {
      listCalls += 1
      return Response.json({ data: {
        page: 0, size: 20, totalElements: listCalls > 2 ? 2 : 1,
        unreadCount: listCalls > 2 ? 2 : 1,
        items: [{ id: 20, type: 'STOCK_SHORTAGE', storeId: 21, itemId: null, notifiedAt, readAt: null }],
      } })
    }
    if (method === 'PATCH') return readResponse.promise
    return Response.json({ data: { id: 21, name: '해운대점' } })
  }, () => {})

  markStoreSelected(1, 21)
  await render('OWNER')
  await act(async () => bell().click())
  await click('재고 부족')
  await act(async () => bell().click())
  await act(async () => bell().click())
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 2건')

  await act(async () => readResponse.resolve(Response.json({ data: { unreadCount: 0 } })))

  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 2건')
})

test('읽지 않은 이용권 만료 알림은 읽음 처리 응답 후 결제 화면으로 이동한다', async context => {
  const calls = []
  const moves = []
  const notifiedAt = '2026-12-16T00:00:00Z'
  let readAt = null
  let unreadCount = 1
  const render = await mount(context, (path, method) => {
    calls.push([method, path])
    if (path.startsWith('/api/notifications?')) return Response.json({ data: {
      page: 0, size: 20, totalElements: 1, unreadCount,
      items: [{ id: 14, type: 'ENTITLEMENT_EXPIRY', storeId: null, itemId: null, notifiedAt, readAt }],
    } })
    if (method === 'PATCH' && path === '/api/notifications/14/read') {
      readAt = notifiedAt
      unreadCount = 0
      return Response.json({ data: { unreadCount } })
    }
    throw new Error(`예상하지 않은 요청 ${method} ${path}`)
  }, path => {
    assert.equal(readAt, notifiedAt)
    moves.push(path)
  })

  await render('OWNER')
  await act(async () => bell().click())
  await click('이용권 만료 예정')

  assert.deepEqual(calls.filter(([, path]) => path.includes('/read')), [['PATCH', '/api/notifications/14/read']])
  assert.deepEqual(moves, ['/billing'])
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 0건')
})

test('이미 읽은 이용권 만료 알림은 중복 PATCH 없이 결제 화면으로 이동한다', async context => {
  const calls = []
  const notifiedAt = '2026-12-16T00:00:00Z'
  const render = await mount(context, (path, method) => {
    calls.push([method, path])
    if (path.startsWith('/api/notifications?')) return Response.json({ data: {
      page: 0, size: 20, totalElements: 1, unreadCount: 0,
      items: [{ id: 15, type: 'ENTITLEMENT_EXPIRY', storeId: null, itemId: null, notifiedAt, readAt: notifiedAt }],
    } })
    throw new Error(`예상하지 않은 요청 ${method} ${path}`)
  }, path => calls.push(['NAVIGATE', path]))

  await render('OWNER')
  await act(async () => bell().click())
  await click('이용권 만료 예정')

  assert.deepEqual(calls.filter(([, path]) => path.includes('/read')), [])
  assert.deepEqual(calls.filter(([method]) => method === 'NAVIGATE'), [['NAVIGATE', '/billing']])
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 0건')
})

test('이용권 만료 알림 읽음 저장에 실패하면 미열람 상태를 유지하고 결제 화면으로 이동한다', async context => {
  const moves = []
  const notifiedAt = '2026-12-16T00:00:00Z'
  const render = await mount(context, (path, method) => {
    if (path.startsWith('/api/notifications?')) return Response.json({ data: {
      page: 0, size: 20, totalElements: 1, unreadCount: 1,
      items: [{ id: 16, type: 'ENTITLEMENT_EXPIRY', storeId: null, itemId: null, notifiedAt, readAt: null }],
    } })
    if (method === 'PATCH') return Response.json({ status: 500, code: 'INTERNAL_ERROR', message: '오류', errors: [], traceId: 'billing-read-failed' }, { status: 500 })
    throw new Error(`예상하지 않은 요청 ${method} ${path}`)
  }, path => moves.push(path))

  await render('OWNER')
  await act(async () => bell().click())
  await click('이용권 만료 예정')

  assert.deepEqual(moves, ['/billing'])
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 1건')
  assert.match(panel().querySelector('[data-type="ENTITLEMENT_EXPIRY"]').textContent, /읽음 처리/)
  assert.match(panel().querySelector('[role="alert"]').textContent, /읽음 처리하지 못했습니다/)
})

test('결제 화면 이동을 취소해도 성공한 읽음 응답의 미열람 수는 반영한다', async context => {
  const moves = []
  const readResponse = Promise.withResolvers()
  let readStarted = false
  const notifiedAt = '2026-12-16T00:00:00Z'
  const render = await mount(context, (path, method) => {
    if (path.startsWith('/api/notifications?')) return Response.json({ data: {
      page: 0, size: 20, totalElements: 1, unreadCount: 1,
      items: [{ id: 17, type: 'ENTITLEMENT_EXPIRY', storeId: null, itemId: null, notifiedAt, readAt: null }],
    } })
    if (method === 'PATCH') {
      readStarted = true
      return readResponse.promise
    }
    throw new Error(`예상하지 않은 요청 ${method} ${path}`)
  }, path => moves.push(path))

  await render('OWNER')
  await act(async () => bell().click())
  await click('이용권 만료 예정')
  assert.equal(readStarted, true)
  await act(async () => bell().click())
  await act(async () => readResponse.resolve(Response.json({ data: { unreadCount: 0 } })))

  assert.deepEqual(moves, [])
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 0건')
})

test('이미 읽은 재고 알림 제목을 눌러도 미열람 수는 다시 감소하지 않는다', async context => {
  const calls = []
  const notifiedAt = '2026-12-16T00:00:00Z'
  const render = await mount(context, (path, method) => {
    calls.push([method, path])
    if (path.startsWith('/api/notifications?')) return Response.json({ data: {
      page: 0, size: 20, totalElements: 1, unreadCount: 0,
      items: [{ id: 9, type: 'STOCK_EXCESS', storeId: 21, itemId: 41, notifiedAt, readAt: notifiedAt }],
    } })
    return Response.json({ data: { id: 21, name: '해운대점' } })
  }, () => {})

  await render('OWNER')
  await act(async () => bell().click())
  await click('재고 과잉')
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 0건')
  assert.deepEqual(calls.filter(([, path]) => path.includes('/read')), [])
})

test('패널을 다시 열면 변경된 건수를 반영하고 잘못된 응답은 렌더링하거나 읽음 처리하지 않는다', async context => {
  const item = { id: 1, type: 'ENTITLEMENT_EXPIRY', storeId: null, itemId: null,
    notifiedAt: '2026-12-16T00:00:00Z', readAt: null }
  let data = { page: 0, size: 20, totalElements: 1, unreadCount: 1, items: [item] }
  const writes = []
  const render = await mount(context, (path, method) => {
    if (method === 'PATCH') writes.push(path)
    return Response.json({ data })
  })
  await render('OWNER')
  assert.equal(bell().textContent, '1')
  data = { ...data, unreadCount: 0, items: [{ ...item, readAt: item.notifiedAt }] }
  await act(async () => bell().click())
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 0건')
  assert.doesNotMatch(panel().textContent, /읽음 처리/)

  for (const corrupt of [{ unreadCount: 'invalid' }, { page: 1 }, { items: [{ ...item, notifiedAt: 'invalid' }] },
    { items: [{ ...item, id: undefined }] }]) {
    const current = data
    data = { ...current, ...corrupt }
    if (panel().querySelector('[role=alert]')) await click('다시 시도')
    else {
      await act(async () => bell().click())
      await act(async () => bell().click())
    }
    assert.match(panel().textContent, /알림을 불러오지 못했습니다/)
    assert.equal(bell().getAttribute('aria-label'), '알림, 마지막 확인 미열람 0건')
    assert.doesNotMatch(panel().textContent, /읽음 처리/)
    data = current
  }
  assert.deepEqual(writes, [])
})

test('점포 응답 ID가 다르거나 이동이 실패하면 기존 선택을 보존한다', async context => {
  const storeId = '9007199254740993'
  let returnedStoreId = '9007199254740992'
  const moves = []
  const item = `{"id":1,"type":"STOCK_SHORTAGE","storeId":${storeId},"itemId":null,"notifiedAt":"2026-12-16T00:00:00Z","readAt":null}`
  const render = await mount(context, (path, method) => {
    if (method === 'PATCH') return Response.json({ data: { unreadCount: 0 } })
    assert.equal(method, 'GET')
    if (path === `/api/stores/${storeId}`) return new Response(`{"data":{"id":${returnedStoreId}}}`, {
      headers: { 'Content-Type': 'application/json' },
    })
    assert.equal(path, '/api/notifications?page=0&size=20')
    return new Response(`{"data":{"page":0,"size":20,"totalElements":1,"unreadCount":1,"items":[${item}]}}`, {
      headers: { 'Content-Type': 'application/json' },
    })
  }, path => {
    moves.push([path, getSelectedStoreId(1)])
    throw new Error('navigation failed')
  })
  markStoreSelected(1, 21)
  await render('OWNER')
  await act(async () => bell().click())
  await click('재고 부족')
  assert.equal(getSelectedStoreId(1), '21')
  assert.deepEqual(moves, [])
  returnedStoreId = storeId
  await click('재고 부족')
  assert.equal(getSelectedStoreId(1), '21')
  assert.deepEqual(moves, [[`/stores/${storeId}/items`, storeId]])
  assert.match(panel().querySelector('[role=alert]').textContent, /요청을 처리할 수 없습니다/)
})

test('헤더가 사라진 뒤 도착한 점포 확인 응답은 이동과 선택 기록을 바꾸지 않는다', async context => {
  const moves = []
  const storeResponse = Promise.withResolvers()
  const render = await mount(context, path => {
    if (path === '/api/stores/22') return storeResponse.promise
    return Response.json({ data: { page: 0, size: 20, totalElements: 1, unreadCount: 1, items: [{
      id: 1, type: 'STOCK_SHORTAGE', storeId: 22, itemId: null, notifiedAt: '2026-12-16T00:00:00Z', readAt: null,
    }] } })
  }, path => moves.push(path))

  markStoreSelected(1, 21)
  await render('OWNER')
  await act(async () => bell().click())
  await click('재고 부족')
  await render('STAFF')
  await act(async () => storeResponse.resolve(Response.json({ data: { id: 22 } })))
  assert.equal(bell(), null)
  assert.equal(getSelectedStoreId(1), '21')
  assert.deepEqual(moves, [])
})

const dismissPanel = {
  'Esc': () => document.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true })),
  '외부 클릭': () => document.body.dispatchEvent(new window.MouseEvent('pointerdown', { bubbles: true })),
  '종 아이콘 재클릭': () => bell().click(),
}

for (const [method, dismiss] of Object.entries(dismissPanel)) {
  test(`패널 닫기(${method}) 후 지연된 점포 응답을 무시하고 새 알림에서 이동할 수 있다`, async context => {
    const moves = []
    const storeResponse = Promise.withResolvers()
    const notifiedAt = '2026-12-16T00:00:00Z'
    let navigationStarted = false
    let delayStoreLookup = false
    let storeId = 22
    const render = await mount(context, path => {
      if (path === '/api/stores/22' && delayStoreLookup) {
        navigationStarted = true
        return storeResponse.promise
      }
      if (path === '/api/stores/22' || path === '/api/stores/23') {
        return Response.json({ data: { id: Number(path.split('/').at(-1)), name: '테스트 점포' } })
      }
      assert.equal(path, '/api/notifications?page=0&size=20')
      return Response.json({ data: { page: 0, size: 20, totalElements: 1, unreadCount: 1, items: [{
        id: storeId, type: storeId === 22 ? 'STOCK_SHORTAGE' : 'STOCK_EXCESS',
        storeId, itemId: null, notifiedAt, readAt: null,
      }] } })
    }, path => moves.push(path))

    markStoreSelected(1, 21)
    await render('OWNER')
    const trigger = bell()
    await act(async () => trigger.click())
    delayStoreLookup = true
    await click('재고 부족')
    assert.equal(navigationStarted, true)
    await act(async () => dismiss())
    assert.equal(bell(), trigger)
    assert.equal(panel().hidden, true)
    await act(async () => storeResponse.resolve(Response.json({ data: { id: 22 } })))
    assert.deepEqual(moves, [])
    assert.equal(getSelectedStoreId(1), '21')

    storeId = 23
    await act(async () => trigger.click())
    await click('재고 과잉')
    assert.deepEqual(moves, ['/stores/23/items'])
    assert.equal(getSelectedStoreId(1), '23')
  })
}

test('읽음 요청을 보낸 뒤 패널을 닫아도 응답의 미열람 건수를 배지에 반영한다', async context => {
  const readResponse = Promise.withResolvers()
  const notifiedAt = '2026-12-16T00:00:00Z'
  let readAt = null
  let readStarted = false
  const render = await mount(context, (path, method) => {
    if (method === 'PATCH') {
      assert.equal(path, '/api/notifications/1/read')
      readStarted = true
      return readResponse.promise
    }
    return Response.json({ data: { page: 0, size: 20, totalElements: 1, unreadCount: readAt ? 0 : 1, items: [{
      id: 1, type: 'STOCK_SHORTAGE', storeId: 21, itemId: null, notifiedAt, readAt,
    }] } })
  })

  await render('OWNER')
  await act(async () => bell().click())
  await click('읽음 처리')
  assert.equal(readStarted, true)
  await act(async () => bell().click())
  assert.equal(panel().hidden, true)
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 1건')
  readAt = notifiedAt
  await act(async () => readResponse.resolve(Response.json({ data: { unreadCount: 0 } })))
  assert.equal(panel().hidden, true)
  assert.equal(bell().getAttribute('aria-label'), '알림, 미열람 0건')
})

test('확인한 이름부터 표시하고 같은 목록을 다시 열 때 품목 요청을 재사용한다', async context => {
  const delayedItem = Promise.withResolvers()
  const itemRequests = []
  let storeRequests = 0
  const items = Array.from({ length: 19 }, (_, index) => ({
    id: index + 1, type: 'STOCK_SHORTAGE', storeId: 22, itemId: index + 1,
    notifiedAt: '2026-12-16T00:00:00Z', readAt: null,
  }))
  const render = await mount(context, path => {
    if (path === '/api/stores/22') {
      storeRequests++
      return Response.json({ data: { id: 22, name: '가게B' } })
    }
    const itemPath = /^\/api\/stores\/22\/items\/(\d+)$/.exec(path)
    if (itemPath) {
      const itemId = Number(itemPath[1])
      itemRequests.push(itemId)
      if (itemId === 19) return delayedItem.promise
      return Response.json({ data: { id: itemId, name: itemId === 1 ? '우유' : `품목 ${itemId}` } })
    }
    assert.equal(path, '/api/notifications?page=0&size=20')
    return Response.json({ data: { page: 0, size: 20, totalElements: 19, unreadCount: 19, items } })
  }, undefined, { mockItemDetails: false })

  await render('OWNER')
  await act(async () => bell().click())
  assert.match(panel().querySelector('li:first-child').textContent, /가게B · 우유/)
  assert.match(panel().querySelector('li:last-child').textContent, /가게B · 품목 이름 확인 중/)
  assert.equal(itemRequests.length, 19)
  assert.equal(storeRequests, 1)

  await act(async () => bell().click())
  await act(async () => bell().click())
  assert.match(panel().querySelector('li:first-child').textContent, /가게B · 우유/)
  assert.match(panel().querySelector('li:last-child').textContent, /가게B · 품목 이름 확인 중/)
  assert.equal(itemRequests.length, 19)
  assert.equal(storeRequests, 1)

  await act(async () => delayedItem.resolve(Response.json({ code: 'RESOURCE_NOT_FOUND' }, { status: 404 })))
  assert.match(panel().querySelector('li:first-child').textContent, /가게B · 우유/)
  assert.match(panel().querySelector('li:last-child').textContent, /가게B · 품목 이름 확인 불가/)

  await act(async () => bell().click())
  await act(async () => bell().click())
  assert.equal(itemRequests.length, 20)
  assert.equal(itemRequests.at(-1), 19)
  assert.equal(storeRequests, 1)
})
