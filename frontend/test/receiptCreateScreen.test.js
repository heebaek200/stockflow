import { dialogHarness } from './support/dialogs.js'
import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores/21/receipts' })
const { window } = dom
for (const name of ['window', 'document', 'location', 'history', 'localStorage', 'sessionStorage']) {
  Object.defineProperty(globalThis, name, { configurable: true, value: name === 'window' ? window : window[name] })
}
Object.defineProperty(globalThis, 'navigator', {
  configurable: true,
  value: { userAgent: window.navigator.userAgent, locks: { request: (_name, callback) => callback() } },
})
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
globalThis.IS_REACT_ACT_ENVIRONMENT = true

const { createRoot } = await import('react-dom/client')
const vite = await createServer({
  server: { middlewareMode: true, ws: false, hmr: false }, appType: 'custom',
})
test.after(async () => { await vite.close(); window.close() })

const [{ ReceiptCreateForm }, { ReceiptsPage }, { createReceipt }, { signIn }, { App }] = await Promise.all([
  vite.ssrLoadModule('/src/pages/receipts/ReceiptCreateForm.jsx'),
  vite.ssrLoadModule('/src/pages/receipts/ReceiptsPage.jsx'),
  vite.ssrLoadModule('/src/api/receiptApi.js'),
  vite.ssrLoadModule('/src/auth/session.js'),
  vite.ssrLoadModule('/src/app/App.jsx'),
])
const dialogs = await dialogHarness(vite, window)
const mountPoint = document.getElementById('root')
const items = [{ id: 7, name: '원두', baseUnit: 'G' }, { id: 8, name: '우유', baseUnit: 'ML' }]
const ok = data => Response.json({ data })
const field = name => [...mountPoint.querySelectorAll('input, select')].find(input => input.name === name)

/** 입력 이벤트와 실제 API 모듈을 사용하고 응답만 테스트에서 제어한다. */
async function mount(context, { save, stocks, history, entitlement = 'ACTIVE', staffRoute, ownerRoute, catalog = items,
  check = () => ok({ warnings: [] }), staff = Boolean(staffRoute), expired = () => false,
  loadCatalog = () => ok({ items: catalog, totalElements: catalog.length }) } = {}) {
  sessionStorage.clear()
  const account = staff
    ? { accountId: 2, role: 'STAFF', entitlementActive: entitlement === 'ACTIVE',
      staffContext: { storeId: 21, canViewDashboard: false } }
    : { accountId: 1, role: 'OWNER', ownerContext: { entitlementState: entitlement } }
  if (staffRoute || ownerRoute) window.history.replaceState(null, '', staffRoute ?? ownerRoute)
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  const unexpected = []
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/owners/login' || url === '/api/auth/staff/login') {
      return ok({ accessToken: `test.${token}.test`, expiresIn: 900 })
    }
    if (url === '/api/auth/me') {
      if (!expired()) return ok(account)
      return ok(staff ? {...account, entitlementActive: false} : {...account, ownerContext: {entitlementState: 'INACTIVE'}})
    }
    if (ownerRoute && url === '/api/stores/21' && options.method === 'GET') return ok({ id: 21, name: '테스트 점포' })
    if (url === '/api/stores/21/receipts/quantity-check' && options.method === 'POST') {
      return check(JSON.parse(options.body))
    }
    if (url === '/api/stores/21/receipts' && options.method === 'POST' && save) {
      return save(JSON.parse(options.body), options.headers['Idempotency-Key'])
    }
    if (options.method === 'GET') {
      const path = new URL(url, window.location.origin)
      if (ownerRoute && path.pathname === '/api/notifications') {
        return ok({ items: [], page: 0, size: 20, totalElements: 0, unreadCount: 0 })
      }
      if (ownerRoute && path.pathname === '/api/stores') return ok({ items: [], page: 0, size: 100, totalElements: 0 })
      if (path.pathname === '/api/stores/21/items') return loadCatalog()
      if (history && path.pathname.startsWith('/api/stores/21/receipts')) return history(path)
    }
    const selected = items.find(item => url === `/api/stores/21/items/${item.id}/stock`)
    if (selected) {
      const stock = { itemId: selected.id, quantity: selected.id === 7 ? 3 : 20, unit: selected.baseUnit, version: 1 }
      return stocks ? stocks(stock) : ok(stock)
    }
    unexpected.push(url)
    return new Response(null, { status: 500 })
  })
  await signIn(staff ? 'staff' : 'owner', {})
  let root = createRoot(mountPoint)
  context.after(async () => {
    await act(async () => root.unmount())
    assert.deepEqual(unexpected, [])
  })
  const view = staffRoute || ownerRoute ? React.createElement(App)
    : history ? React.createElement(ReceiptsPage, { account, storeId: '21' })
    : React.createElement(ReceiptCreateForm, { storeId: '21', items, onSave: body => createReceipt('21', body, crypto.randomUUID()) })
  await act(async () => root.render(dialogs.wrap(view)))
  return async () => {
    await act(async () => root.unmount())
    root = createRoot(mountPoint)
    await act(async () => root.render(dialogs.wrap(view)))
  }
}

async function click(label) {
  const target = [...mountPoint.querySelectorAll('button')].find(button => button.textContent === label)
  assert.ok(target, label)
  const save = label === '실입고 저장' && target.matches(':enabled') && !target.matches(':disabled')
  await act(async () => target.click())
  if (save) await dialogs.accept('저장')
}

async function fill(name, value) {
  const input = field(name)
  assert.ok(input, name)
  const select = input instanceof window.HTMLSelectElement
  const type = select ? window.HTMLSelectElement : window.HTMLInputElement
  await act(async () => {
    Object.getOwnPropertyDescriptor(type.prototype, 'value').set.call(input, value)
    input.dispatchEvent(new window.Event(select ? 'change' : 'input', { bubbles: true }))
  })
}

for (const [staff, code] of [[false, 'ENTITLEMENT_REQUIRED'], [true, 'ENTITLEMENT_REQUIRED'], [true, 'ACCESS_DENIED']]) {
  test(`실입고 비교 거절 ${staff ? '점원' : '점주'} ${code} 안내 후 입력을 유지하고 재제출을 막는다`, async context => {
    let checks = 0
    let writes = 0
    await mount(context, {
      staff, expired: () => checks > 0 && code === 'ENTITLEMENT_REQUIRED',
      history: () => ok({page: 0, size: 20, totalElements: 0, items: []}),
      check() {
        checks++
        return Response.json({code, message: '거절', traceId: 'qa-receipt-check'}, {status: 403})
      },
      save() { writes++; return ok({id: 31, stocks: []}) },
    })
    await fill('receivedAt', '2026-12-22T09:00')
    await fill('items[0].itemId', '7')
    await fill('items[0].quantity', '9000')
    const form = field('receivedAt').form
    await act(async () => form.requestSubmit())
    assert.equal(mountPoint.querySelector('dialog[open]'), null)
    assert.match(mountPoint.textContent, /qa-receipt-check/)
    assert.match(mountPoint.textContent, code === 'ACCESS_DENIED' ? /권한이 없습니다/ : staff ? /점주에게/ : /이용권이 만료되어/)
    assert.equal(Boolean(mountPoint.querySelector('a[href="/billing"]')), !staff)
    assert.equal(field('receivedAt').value, '2026-12-22T09:00')
    assert.equal(field('items[0].quantity').value, '9000')
    assert.equal(field('receivedAt').closest('fieldset').disabled, true)
    await act(async () => form.requestSubmit())
    assert.equal(checks, 1)
    assert.equal(writes, 0)
  })
}

test('점주 실입고 저장 중 이용권 만료를 받으면 결제 안내를 표시하고 입력을 보존한 채 저장을 막는다', async context => {
  let writes = 0
  await mount(context, {
    history: () => ok({ page: 0, size: 20, totalElements: 0, items: [] }),
    save: () => {
      writes++
      return Response.json({ code: 'ENTITLEMENT_REQUIRED', message: '이용권을 확인해 주세요.', traceId: 'qa-receipt-denied' }, { status: 403 })
    },
  })
  await fill('receivedAt', '2026-12-22T09:00')
  await fill('items[0].itemId', '7')
  await fill('items[0].quantity', '2')
  await click('실입고 저장')

  assert.match(mountPoint.textContent, /이용권 상태를 확인할 수 없어/)
  assert.equal(mountPoint.querySelector('a[href="/billing"]')?.textContent, '결제·환불로 이동')
  assert.match(mountPoint.textContent, /qa-receipt-denied/)
  assert.equal(mountPoint.querySelectorAll('[role="alert"]').length, 0)
  assert.equal(field('receivedAt').value, '2026-12-22T09:00')
  assert.equal(field('items[0].quantity').value, '2')
  assert.equal(field('receivedAt').closest('fieldset').disabled, true)
  await act(async () => field('receivedAt').form.requestSubmit())
  assert.equal(writes, 1)
})

test('두 번째 행의 서버 오류와 공통 장애 후 입력을 유지하고, 성공한 뒤에만 비운다', async context => {
  const bodies = []
  await mount(context, { save(body) {
    bodies.push(body)
    if (bodies.length === 1) {
      return Response.json({
        code: 'VALIDATION_FAILED', message: '입력값을 확인해 주세요.',
        errors: [{ field: 'items[1].quantity', message: '두 번째 품목의 수량을 확인해 주세요.' }],
      }, { status: 400 })
    }
    if (bodies.length === 2) {
      return Response.json({ code: 'INTERNAL_ERROR', message: '입고를 처리하지 못했습니다.' }, { status: 500 })
    }
    return Response.json({ data: { id: 31, stocks: [] } }, { status: 201 })
  } })

  await fill('receivedAt', '2026-12-11T09:00')
  await fill('items[0].itemId', '7')
  await fill('items[0].quantity', '2')
  await click('품목 추가')
  await fill('items[1].itemId', '8')
  await fill('items[1].quantity', '4')
  assert.match(mountPoint.textContent, /현재고 3 g/)
  assert.match(mountPoint.textContent, /현재고 20 mL/)

  await click('실입고 저장')
  const secondQuantity = field('items[1].quantity')
  assert.equal(document.getElementById(secondQuantity.getAttribute('aria-describedby')).textContent,
    '두 번째 품목의 수량을 확인해 주세요.')
  assert.equal(field('items[0].quantity').value, '2')
  assert.equal(secondQuantity.value, '4')

  await click('실입고 저장')
  assert.match(mountPoint.textContent, /입고를 처리하지 못했습니다/)
  assert.equal(field('receivedAt').value, '2026-12-11T09:00')
  assert.equal(field('items[1].itemId').value, '8')
  assert.equal(field('items[1].quantity').value, '4')
  assert.deepEqual(bodies[0], {
    receivedAt: '2026-12-11T09:00:00+09:00',
    items: [{ itemId: 7, quantity: 2 }, { itemId: 8, quantity: 4 }],
  })

  await click('실입고 저장')
  assert.equal(bodies.length, 3)
  assert.equal(field('receivedAt').value, '')
  assert.equal(field('items[0].quantity').value, '')
  assert.equal(field('items[1].quantity'), undefined)
})

test('품목을 바꾼 뒤 늦게 온 이전 현재고는 표시하지 않고, 행 제거 후 남은 입력을 유지한다', async context => {
  const previous = Promise.withResolvers()
  await mount(context, { stocks: stock => stock.itemId === 7 ? previous.promise : ok(stock) })

  await fill('items[0].itemId', '7')
  await fill('items[0].itemId', '8')
  await fill('items[0].quantity', '4')
  await act(async () => previous.resolve(ok({ itemId: 7, quantity: 3, unit: 'G', version: 1 })))
  assert.match(mountPoint.textContent, /현재고 20 mL/)
  assert.doesNotMatch(mountPoint.textContent, /현재고 3 g/)

  await click('품목 추가')
  await click('품목 2 제거')
  assert.equal(field('items[0].itemId').value, '8')
  assert.equal(field('items[0].quantity').value, '4')
  assert.equal(field('items[1].quantity'), undefined)
})

test('두 품목을 한 번 저장하면 빈 이력에서 새 목록·상세·현재고가 표시된다', async context => {
  let body
  const reads = []
  const receipt = {
    id: 31, receivedAt: '2026-12-11T09:00:00+09:00', cancelled: false,
    items: [{ lineId: 1, itemId: 7, quantity: 2, effectiveQuantity: 2 },
      { lineId: 2, itemId: 8, quantity: 4, effectiveQuantity: 4 }],
  }
  await mount(context, {
    save(data) {
      body = data
      return ok({ id: receipt.id, stocks: [
        { itemId: 7, quantity: 5, version: 2, unit: 'G' },
        { itemId: 8, quantity: 24, version: 2, unit: 'ML' },
      ] })
    },
    history(path) {
      reads.push(path.pathname + path.search)
      if (path.pathname.endsWith('/31')) return ok(receipt)
      return ok({ items: body ? [receipt] : [], page: 0, size: 20, totalElements: body ? 1 : 0 })
    },
  })

  assert.match(mountPoint.textContent, /조건에 맞는 입고 기록이 없습니다/)
  await fill('receivedAt', '2026-12-11T09:00')
  await fill('items[0].itemId', '7')
  await fill('items[0].quantity', '2')
  await click('품목 추가')
  await fill('items[1].itemId', '8')
  await fill('items[1].quantity', '4')
  await click('실입고 저장')

  assert.deepEqual(body.items, [{ itemId: 7, quantity: 2 }, { itemId: 8, quantity: 4 }])
  assert.equal(reads.filter(url => url.endsWith('/receipts?page=0&size=20')).length, 2)
  assert.ok(reads.includes('/api/stores/21/receipts/31'))
  assert.match(mountPoint.textContent, /실입고 상세/)
  assert.match(mountPoint.textContent, /원두5 g/)
  assert.match(mountPoint.textContent, /우유24 mL/)
  assert.doesNotMatch(mountPoint.textContent, /조건에 맞는 입고 기록이 없습니다/)
})

test('내용이 같은 이전 입고가 있어도 이번 요청 키가 확인되기 전까지 입력을 유지한다', async context => {
  const previous = {
    id: 30, receivedAt: '2026-12-11T00:00:00Z', cancelled: false,
    items: [{ itemId: 7, lineId: 1, quantity: 2, effectiveQuantity: 2 }],
  }
  const pending = Promise.withResolvers()
  const requests = []
  const details = []
  await mount(context, {
    save(body, key) {
      requests.push({body, key})
      if (requests.length === 1) throw new TypeError('서버에 도달하기 전에 연결 끊김')
      return pending.promise
    },
    history(path) {
      if (path.pathname.endsWith('/31')) {
        details.push(31)
        return ok({ ...previous, id: 31 })
      }
      return ok({ items: [previous], page: 0, size: 20, totalElements: 1 })
    },
  })

  await fill('receivedAt', '2026-12-11T09:00')
  await fill('items[0].itemId', '7')
  await fill('items[0].quantity', '2')
  await click('실입고 저장')
  assert.match(mountPoint.textContent, /저장 결과를 확인할 수 없습니다/)
  assert.equal(field('items[0].quantity').value, '2')
  assert.ok(field('receivedAt').matches(':disabled'))
  await click('실입고 저장')
  assert.equal(requests.length, 1)

  await click('같은 요청 다시 확인')
  assert.match(requests[0].key, /^[a-f0-9-]{36}$/)
  assert.deepEqual(requests, [requests[0], requests[0]])
  assert.equal(field('items[0].quantity').value, '2')
  assert.deepEqual(details, [])
  await act(async () => pending.resolve(ok({ id: 31, stocks: [] })))
  assert.equal(field('items[0].quantity').value, '')
  assert.deepEqual(details, [31])
})

test('서버 저장 후 응답이 끊기면 같은 키만 다시 보내고 재확인 실패 시 잠금을 유지한다', async context => {
  const keys = []
  const saved = new Map()
  const reopen = await mount(context, {
    save(body, key) {
      keys.push(key)
      if (!saved.has(key)) saved.set(key, { id: 31, receivedAt: body.receivedAt, cancelled: false,
        items: body.items.map((line, index) => ({ ...line, lineId: index + 1, effectiveQuantity: line.quantity })) })
      if (keys.length === 1) throw new TypeError('응답 연결 끊김')
      if (keys.length === 2) {
        return Response.json({ code: 'INTERNAL_ERROR', message: '저장 결과를 확인하지 못했습니다.' }, { status: 503 })
      }
      return ok({ id: saved.get(key).id, stocks: [{ itemId: 7, quantity: 2, unit: 'G', version: 1 }] })
    },
    history(path) {
      if (path.pathname.endsWith('/31')) return ok([...saved.values()][0])
      return ok({ items: [...saved.values()], page: 0, size: 20, totalElements: saved.size })
    },
  })

  await fill('receivedAt', '2026-12-11T09:00')
  await fill('items[0].itemId', '7')
  await fill('items[0].quantity', '2')
  await click('실입고 저장')
  await reopen()
  assert.equal(field('items[0].quantity').value, '2')
  assert.ok(field('receivedAt').matches(':disabled'))
  await click('같은 요청 다시 확인')
  assert.match(mountPoint.textContent, /저장 결과를 확인하지 못했습니다/)
  assert.equal(field('items[0].quantity').value, '2')
  await click('실입고 저장')
  assert.equal(keys.length, 2)
  await click('같은 요청 다시 확인')
  assert.deepEqual(keys, [keys[0], keys[0], keys[0]])
  assert.equal(saved.size, 1)
  assert.match(mountPoint.textContent, /원두2 g/)
  assert.equal(field('items[0].quantity').value, '')
})

test('같은 요청이 품목 오류로 거절되면 다른 행을 유지하고 새 키로 수정한 입고를 저장한다', async context => {
  const requests = []
  const activeItems = [...items]
  const itemError = '이 점포의 활성 품목을 선택해 주세요.'
  const delayedCatalog = Promise.withResolvers()
  let catalogLoads = 0
  let receipt
  const reopen = await mount(context, {
    loadCatalog() {
      catalogLoads += 1
      if (catalogLoads === 1) return ok({ items: activeItems, totalElements: activeItems.length })
      return delayedCatalog.promise
    },
    save(body, key) {
      requests.push({ body, key })
      if (requests.length <= 2) throw new TypeError('응답 연결 끊김')
      if (body.items.some(line => !activeItems.some(item => item.id === line.itemId))) {
        return Response.json({
          code: 'VALIDATION_FAILED', message: '입력값을 확인해 주세요.',
          errors: [{ field: 'items[0].itemId', code: 'INVALID_VALUE', message: itemError }],
        }, { status: 400 })
      }
      receipt = { id: 31, receivedAt: body.receivedAt, cancelled: false,
        items: [{ ...body.items[0], lineId: 1, effectiveQuantity: body.items[0].quantity }] }
      return ok({ id: receipt.id, stocks: [{ itemId: 8, quantity: 24, unit: 'ML', version: 2 }] })
    },
    history(path) {
      if (path.pathname.endsWith('/31')) return ok(receipt)
      return ok({ items: receipt ? [receipt] : [], page: 0, size: 20, totalElements: Number(Boolean(receipt)) })
    },
  })

  await fill('receivedAt', '2026-12-11T09:00')
  await fill('items[0].itemId', '7')
  await fill('items[0].quantity', '2')
  await click('품목 추가')
  await fill('items[1].itemId', '8')
  await fill('items[1].quantity', '4')
  await click('실입고 저장')
  activeItems.shift()
  await reopen()
  assert.equal(catalogLoads, 2)
  assert.equal(field('receivedAt'), undefined)
  const retry = [...mountPoint.querySelectorAll('button')].find(button => button.textContent === '같은 요청 다시 확인')
  assert.ok(retry)
  assert.equal(retry.disabled, true)
  await click('같은 요청 다시 확인')
  assert.equal(requests.length, 1)

  await act(async () => delayedCatalog.resolve(ok({ items: activeItems, totalElements: activeItems.length })))
  assert.equal(retry.disabled, false)
  assert.equal(field('receivedAt').value, '2026-12-11T09:00')
  assert.equal(field('items[0].itemId').value, '7')
  assert.equal(field('items[0].quantity').value, '2')
  assert.ok(field('receivedAt').matches(':disabled'))

  await click('같은 요청 다시 확인')
  assert.deepEqual(requests[1], requests[0])
  assert.ok(field('receivedAt').matches(':disabled'))
  assert.equal(sessionStorage.length, 1)

  await click('같은 요청 다시 확인')
  assert.deepEqual(requests[2], requests[0])
  assert.equal(sessionStorage.length, 0)
  const rejected = field('items[0].itemId')
  assert.ok(rejected.matches(':enabled'))
  assert.equal(rejected.getAttribute('aria-invalid'), 'true')
  assert.equal(document.getElementById(rejected.getAttribute('aria-describedby')).textContent, itemError)
  assert.equal(rejected.value, '7')
  assert.equal(field('items[0].quantity').value, '2')
  assert.equal(field('receivedAt').value, '2026-12-11T09:00')
  assert.equal(field('items[1].itemId').value, '8')
  assert.equal(field('items[1].quantity').value, '4')

  await click('품목 1 제거')
  assert.equal(field('items[0].itemId').value, '8')
  assert.equal(field('items[0].quantity').value, '4')
  assert.equal(field('receivedAt').value, '2026-12-11T09:00')
  assert.ok(!mountPoint.textContent.includes(itemError))
  await click('실입고 저장')
  assert.equal(requests.length, 4)
  assert.notEqual(requests[3].key, requests[0].key)
  assert.deepEqual(requests[3].body, { ...requests[0].body, items: [{ itemId: 8, quantity: 4 }] })
  assert.match(mountPoint.textContent, /우유24 mL/)
})

test('만료된 점주는 등록 없이 조회할 수 있고, 페이지 이동은 조회 조건을 보존한다', async context => {
  const reads = []
  await mount(context, {
    entitlement: 'INACTIVE',
    history(path) {
      const { page, fromDate, itemId } = Object.fromEntries(path.searchParams)
      reads.push({ page, fromDate, itemId })
      return ok({ items: [], page: Number(page), size: 20, totalElements: 60 })
    },
  })

  assert.equal(field('receivedAt'), undefined)
  assert.match(mountPoint.textContent, /기존 이력은 조회할 수 있습니다/)
  await fill('fromDate', '2026-12-01')
  await fill('itemId', '7')
  await click('조회')
  await click('다음')
  await fill('itemId', '8')
  await click('조회')

  assert.deepEqual(reads.slice(1), [
    { page: '0', fromDate: '2026-12-01', itemId: '7' },
    { page: '1', fromDate: '2026-12-01', itemId: '7' },
    { page: '0', fromDate: '2026-12-01', itemId: '8' },
  ])
})

test('다품목 입고는 적용된 검색 품목의 유효 수량을 표시하고 필터 해제 시 첫 품목으로 돌아간다', async context => {
  const receipt = {
    id: 31, receivedAt: '2026-12-11T09:00:00+09:00', cancelled: false,
    items: [
      { lineId: 1, itemId: 7, quantity: 400, effectiveQuantity: 400 },
      { lineId: 2, itemId: 8, quantity: 1500, effectiveQuantity: 1350 },
    ],
  }
  const cancelled = { ...receipt, id: 32, cancelled: true,
    items: receipt.items.map(line => ({ ...line, effectiveQuantity: 0 })) }
  await mount(context, {
    history: path => path.pathname.endsWith('/31') ? ok(receipt)
      : ok({ items: [receipt, cancelled], page: 0, size: 20, totalElements: 2 }),
  })
  const rows = () => [...mountPoint.querySelectorAll('.entry-table tbody tr')].map(row => row.textContent)
  assert.match(rows()[0], /원두 외 1건.*400g/)
  await fill('itemId', '8')
  await click('조회')
  assert.match(rows()[0], /우유 외 1건.*1,350mL/)
  assert.match(rows()[1], /우유 외 1건.*0mL.*취소됨/)
  await fill('itemId', '')
  assert.match(rows()[0], /우유 외 1건/)
  await act(async () => mountPoint.querySelector('.entry-open').click())
  assert.match(mountPoint.querySelector('dialog').textContent, /원두.*400g.*우유.*1,500mL.*1,350mL/)
  await act(async () => mountPoint.querySelector('dialog [aria-label="닫기"]').click())
  await click('조회')
  assert.match(rows()[0], /원두 외 1건.*400g/)
})

test('삭제된 품목은 신규 입고에서 제외하고 이력의 후보 또는 직접 입력으로 필터링한다', async context => {
  const requested = []
  const receipt = {
    id: 31, receivedAt: '2026-12-11T09:00:00+09:00', cancelled: false,
    items: [{ lineId: 2, itemId: 8, quantity: 4, effectiveQuantity: 4 }],
  }
  const older = {
    ...receipt, id: 32, items: [{ lineId: 3, itemId: '9007199254740993', quantity: 3, effectiveQuantity: 3 }],
  }
  await mount(context, {
    catalog: [items[0]],
    history(path) {
      if (path.pathname.endsWith('/receipts/31')) return ok(receipt)
      const id = path.searchParams.get('itemId')
      requested.push(id)
      const matches = id === '9007199254740993' ? [older] : [receipt]
      return ok({ items: matches, page: 0, size: 20, totalElements: matches.length })
    },
  })

  assert.equal(field('items[0].itemId').querySelector('option[value="8"]'), null)
  assert.match(mountPoint.textContent, /품목 #8/)
  const suggestions = document.getElementById(field('itemId').getAttribute('list'))
  assert.equal(suggestions.querySelector('option[value="8"]')?.label, '품목 #8')
  await fill('itemId', '8')
  await click('조회')
  await act(async () => mountPoint.querySelector('tbody button').click())
  assert.match(mountPoint.textContent, /최초 수량4유효 수량4/)
  await act(async () => mountPoint.querySelector('dialog [aria-label="닫기"]').click())

  // 아직 후보에 없는 과거 품목도 정확한 ID를 직접 입력해 조회할 수 있다.
  assert.equal(suggestions.querySelector('option[value="9007199254740993"]'), null)
  await fill('itemId', '9007199254740993')
  await click('조회')
  assert.match(mountPoint.textContent, /품목 #9007199254740993/)
  assert.ok(suggestions.querySelector('option[value="8"]'))
  assert.deepEqual(requested, [null, '8', '9007199254740993'])
})

test('소속 점원은 대시보드 권한 없이 실입고에 진입하고 입력 폼을 사용할 수 있다', async context => {
  await mount(context, {
    staffRoute: '/stores/21/receipts',
    history: () => ok({ items: [], page: 0, size: 20, totalElements: 0 }),
  })

  assert.equal(mountPoint.querySelector('h1')?.textContent, '실입고')
  assert.ok(mountPoint.querySelector('a[href="/stores/21/work"]'))
  assert.equal(mountPoint.querySelector('a[href="/stores/21/dashboard"]'), null)
  assert.ok(field('receivedAt'))
})

test('타 점포 실입고 경로는 입고 요청 전에 공통 권한 오류를 표시한다', async context => {
  await mount(context, { staffRoute: '/stores/22/receipts' })

  assert.equal(mountPoint.querySelector('h1')?.textContent, '권한 없음')
  assert.equal(field('receivedAt'), undefined)
  assert.ok(mountPoint.querySelector('a[href="/stores/21/work"]'))
  assert.equal(mountPoint.querySelector('a[href="/stores/22/work"]'), null)
})

test('점원 업무 화면의 실입고 링크는 배정 점포를 사용한다', async context => {
  await mount(context, { staffRoute: '/stores/21/work' })

  const workMenu = mountPoint.querySelector('nav[aria-label="점원 업무 메뉴"]')
  assert.ok(workMenu?.querySelector('a[href="/stores/21/receipts"]'))
})

test('점원은 판매 화면에서 판매 입력을 사용할 수 있고 판매 이력은 볼 수 없다', async context => {
  await mount(context, {
    staffRoute: '/stores/21/sales',
    catalog: [{ id: 7, name: '원두', itemKind: 'RETAIL', baseUnit: 'EA', defaultSaleUnitPrice: 1200 }],
  })

  assert.equal(mountPoint.querySelector('h1')?.textContent, '판매')
  assert.ok(field('quantity'))
  assert.ok(field('amount'))
  assert.equal(mountPoint.querySelector('#sales-history-title'), null)
})

test('점주 메뉴의 실입고 링크로 점포 확인 후 실입고 화면을 연다', async context => {
  const { markStoreSelected } = await vite.ssrLoadModule('/src/pages/stores/storeSelectionState.js')
  markStoreSelected(1, 21)
  await mount(context, {
    ownerRoute: '/stores/21/receipts',
    history: () => ok({ items: [], page: 0, size: 20, totalElements: 0 }),
  })

  assert.equal(mountPoint.querySelector('h1')?.textContent, '실입고')
  assert.ok(mountPoint.querySelector('a[href="/stores/21/receipts"]'))
  assert.ok(field('receivedAt'))
})

for (const action of ['다른 탭에서 점포 전환', '선택 삭제 알림 전에 저장 클릭']) {
  test(`${action} 시 실입고 확인을 취소하고 요청 키와 이전 점포를 남기지 않는다`, async context => {
    const key = 'stockflow.selected-store.1'
    localStorage.setItem(key, '21')
    let attempts = 0
    await mount(context, {
      ownerRoute: '/stores/21/receipts',
      history: () => ok({ items: [], page: 0, size: 20, totalElements: 0 }),
      save() { attempts++; return ok({ id: 31, stocks: [] }) },
    })
    await fill('receivedAt', '2026-12-11T09:00')
    await fill('items[0].itemId', '7')
    await fill('items[0].quantity', '500')
    await act(async () => field('receivedAt').form.requestSubmit())
    const changed = key => window.dispatchEvent(new window.StorageEvent('storage', { key }))
    await act(async () => changed('stockflow.selected-store.2'))
    assert.match(mountPoint.querySelector('dialog[open]').textContent, /원두 500g/)
    if (action === '다른 탭에서 점포 전환') {
      localStorage.setItem(key, '22')
      await act(async () => changed(key))
    } else {
      localStorage.removeItem(key)
      await dialogs.accept('저장')
    }
    assert.equal(location.pathname, '/stores')
    assert.equal(mountPoint.querySelector('h1').textContent, '점포 선택')
    assert.equal(mountPoint.querySelector('dialog[open], [name="receivedAt"]'), null)
    assert.doesNotMatch(mountPoint.textContent, /테스트 점포|원두/)
    assert.equal(attempts, 0)
    assert.equal(sessionStorage.getItem('stockflow.receipt-attempt:OWNER:1:21'), null)
  })
}

test('실입고 경고를 일괄 표시하고 수량 수정 후 다시 비교해 전체를 한 번 저장한다', async context => {
  const checks = []
  const saves = []
  await mount(context, {
    check(body) {
      checks.push(body)
      const warnings = [{ itemId: 8, medianQuantity: 500, multiple: 3 }]
      if (body.items[0].quantity >= 9000) warnings.push({ itemId: 7, medianQuantity: 3000, multiple: 10 })
      return ok({ warnings })
    },
    save(body, key) {
      saves.push({ body, key })
      return ok({ id: 31, stocks: [] })
    },
  })
  await fill('receivedAt', '2026-12-11T09:00')
  await fill('items[0].itemId', '7')
  await fill('items[0].quantity', '30000')
  await click('품목 추가')
  await fill('items[1].itemId', '8')
  await fill('items[1].quantity', '1500')
  const form = field('receivedAt').form
  await act(async () => { form.requestSubmit(); form.requestSubmit() })
  assert.equal(checks.length, 1)
  assert.equal(mountPoint.querySelectorAll('dialog[open]').length, 1)
  const message = () => mountPoint.querySelector('dialog[open]').textContent
  assert.match(message(), /원두.*3,000g.*30,000g.*10배/)
  assert.match(message(), /우유.*500mL.*1,500mL.*3배/)
  await click('수량 수정')
  assert.equal(saves.length, 0)
  assert.equal(field('items[0].quantity').value, '30000')
  await fill('items[0].quantity', '8999')
  await act(async () => form.requestSubmit())
  assert.doesNotMatch(message(), /원두/)
  assert.match(message(), /우유/)
  await dialogs.accept('그대로 입고')
  assert.equal(checks.length, 2)
  assert.deepEqual(checks[1], { items: [{ itemId: 7, quantity: 8999 }, { itemId: 8, quantity: 1500 }] })
  assert.equal(saves.length, 1)
  assert.deepEqual(saves[0].body.items, checks[1].items)
  assert.match(saves[0].key, /^[0-9a-f-]{36}$/)
})

test('실입고 비교 연결 장애를 안내한 뒤 확인을 받으면 저장한다', async context => {
  let saves = 0
  await mount(context, {
    check() { throw new TypeError('연결 끊김') },
    save() { saves++; return ok({ id: 31, stocks: [] }) },
  })
  await fill('receivedAt', '2026-12-11T09:00')
  await fill('items[0].itemId', '7')
  await fill('items[0].quantity', '9000')
  await act(async () => field('receivedAt').form.requestSubmit())
  assert.match(mountPoint.querySelector('dialog[open]').textContent, /비교할 수 없습니다/)
  assert.equal(saves, 0)
  await dialogs.accept('저장')
  assert.equal(saves, 1)
})

test('다품목 실입고 확인을 취소하면 행과 시각을 유지하고 초기화는 빈 행 하나만 남긴다', async context => {
  let attempts = 0
  await mount(context, { save() { attempts++; return ok({ id: 31, stocks: [] }) } })
  await fill('receivedAt', '2026-12-11T09:00')
  await fill('items[0].itemId', '7')
  await fill('items[0].quantity', '500')
  await click('품목 추가')
  await fill('items[1].itemId', '8')
  await fill('items[1].quantity', '1500')
  const form = field('receivedAt').form
  await act(async () => {
    form.requestSubmit()
    form.requestSubmit()
  })
  const confirm = mountPoint.querySelector('dialog[open]')
  assert.match(confirm.textContent, /원두 500g/)
  assert.match(confirm.textContent, /우유 1,500mL/)
  assert.equal(attempts, 0)
  await click('취소')
  assert.equal(mountPoint.querySelector('dialog[open]'), null)
  assert.equal(attempts, 0)
  assert.equal(field('receivedAt').value, '2026-12-11T09:00')
  assert.equal(field('items[1].quantity').value, '1500')
  await click('초기화')
  assert.equal(field('receivedAt').value, '')
  assert.equal(field('items[0].itemId').value, '')
  assert.equal(field('items[1].quantity'), undefined)
})
