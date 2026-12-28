import { dialogHarness } from './support/dialogs.js'
import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores/21/items' })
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

const [{ App }, { ItemsPage }, { signIn }] = await Promise.all([
  vite.ssrLoadModule('/src/app/App.jsx'),
  vite.ssrLoadModule('/src/pages/items/ItemsPage.jsx'),
  vite.ssrLoadModule('/src/auth/session.js'),
])

const dialogs = await dialogHarness(vite, window)
const itemsPath = '/api/stores/21/items'
const item = { id: 7, name: '원두', baseUnit: 'G', itemKind: 'INGREDIENT' }
const owner = { accountId: 1, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
const staff = { accountId: 2, role: 'STAFF', entitlementActive: true, staffContext: { storeId: 21, canViewDashboard: false } }
const stock = (version, quantity) => ({ itemId: item.id, unit: item.baseUnit, version, quantity })
const ok = data => Response.json({ code: 'SUCCESS', data })
const rejected = (status, code, message = code, traceId) => Response.json({ code, message, traceId }, { status })
const list = () => ok({ items: [item], totalElements: 1 })
const mountPoint = document.getElementById('root')

/** 실제 화면과 세션을 사용하고, 테스트가 제어해야 하는 API 응답만 대체한다. */
async function mount(context, { account = owner, currentAccount = () => account, inventory, strict = false }) {
  window.history.replaceState(null, '', '/stores/21/items')
  const token = Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')
  const unexpected = []
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/owners/login' || url === '/api/auth/staff/login') {
      return ok({ accessToken: `test.${token}.test`, expiresIn: 900 })
    }
    if (url === '/api/auth/me') return ok(currentAccount())

    const { pathname, searchParams } = new URL(url, window.location.origin)
    const response = inventory(pathname, searchParams, options)
    if (response !== undefined) return response
    unexpected.push(`${options.method} ${url}`)
    return rejected(500, 'INTERNAL_ERROR')
  })
  await signIn(account.role === 'STAFF' ? 'staff' : 'owner', {})

  const root = createRoot(mountPoint)
  context.after(async () => {
    await act(async () => root.unmount())
    assert.deepEqual(unexpected, [])
  })
  async function render(nextAccount) {
    const view = nextAccount.role === 'STAFF' ? React.createElement(App)
      : React.createElement(ItemsPage, { account: nextAccount, storeId: '21' })
    await act(async () => root.render(dialogs.wrap(strict ? React.createElement(React.StrictMode, null, view) : view)))
  }
  await render(account)
  return render
}

function button(label) {
  return [...mountPoint.querySelectorAll('button')].find(element => element.textContent.trim() === label
    || element.getAttribute('aria-label') === label)
}

async function click(label) {
  const target = button(label)
  assert.ok(target, `버튼을 찾을 수 없음: ${label}`)
  await act(async () => target.click())
}

async function change(input, value) {
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(input, value)
    input.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
}

async function selectOption(select, value) {
  await act(async () => {
    select.value = value
    select.dispatchEvent(new window.Event('change', { bubbles: true }))
  })
}

const rowQuantity = () => mountPoint.querySelector('[data-field="quantity"]')?.textContent
const initialQuantity = () => mountPoint.querySelector('input[name="quantity"]')

test('취소된 이전 이력 요청의 늦은 종료는 새 이력 요청의 로딩을 해제하지 않는다', async context => {
  const first = Promise.withResolvers()
  const second = Promise.withResolvers()
  const movementSignals = []
  await mount(context, { strict: true, inventory(path, _query, options) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/stock')) return ok(stock(1, 5))
    if (path.endsWith('/movements')) {
      movementSignals.push(options.signal)
      return movementSignals.length === 1 ? first.promise : second.promise
    }
  } })

  await click('원두')
  assert.equal(movementSignals.length, 2)
  assert.equal(movementSignals[0].aborted, true)
  assert.equal(movementSignals[1].aborted, false)

  await act(async () => first.resolve(ok({ stock: stock(1, 5), items: [] })))
  const refresh = [...mountPoint.querySelectorAll('button')]
    .find(element => element.textContent.includes('변동 확인') || element.textContent.includes('조회 중'))
  assert.ok(refresh)
  assert.equal(refresh.textContent.includes('조회 중'), true)
  assert.equal(refresh.disabled, true)

  await act(async () => second.resolve(ok({ stock: stock(1, 5), items: [] })))
  const completed = [...mountPoint.querySelectorAll('button')]
    .find(element => element.textContent.includes('새 변동 확인'))
  assert.ok(completed)
  assert.equal(completed.disabled, false)
})

test('취소된 이전 이력 요청의 늦은 실패도 새 요청을 오류나 완료 상태로 바꾸지 않는다', async context => {
  const first = Promise.withResolvers()
  const second = Promise.withResolvers()
  const movementSignals = []
  await mount(context, { strict: true, inventory(path, _query, options) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/stock')) return ok(stock(1, 5))
    if (path.endsWith('/movements')) {
      movementSignals.push(options.signal)
      return movementSignals.length === 1 ? first.promise : second.promise
    }
  } })

  await click('원두')
  assert.equal(movementSignals.length, 2)
  assert.equal(movementSignals[0].aborted, true)
  await act(async () => first.reject(new Error('이전 요청의 늦은 실패')))
  const refresh = [...mountPoint.querySelectorAll('button')]
    .find(element => element.textContent.includes('변동 확인') || element.textContent.includes('조회 중'))
  assert.ok(refresh)
  assert.equal(refresh.textContent.includes('조회 중'), true)
  assert.equal(refresh.disabled, true)
  assert.doesNotMatch(mountPoint.textContent, /이전 요청의 늦은 실패/)

  await act(async () => second.resolve(ok({ stock: stock(1, 5), items: [] })))
  const completed = [...mountPoint.querySelectorAll('button')]
    .find(element => element.textContent.includes('새 변동 확인'))
  assert.ok(completed)
  assert.equal(completed.disabled, false)
})

test('늦게 도착한 버전 0은 최신 이력의 현재고를 되돌리거나 초기 입력을 열지 않는다', async context => {
  const delayedStock = Promise.withResolvers()
  let stockReads = 0
  await mount(context, { inventory(path) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/stock')) return ++stockReads === 1 ? ok(stock(0, 0)) : delayedStock.promise
    if (path.endsWith('/movements')) return ok({ stock: stock(1, 5), items: [] })
  } })

  await click('원두')
  assert.match(mountPoint.textContent, /현재고5g/)
  await act(async () => delayedStock.resolve(ok(stock(0, 0))))
  assert.match(mountPoint.textContent, /현재고5g/)
  assert.equal(rowQuantity(), '5g')
  assert.equal(initialQuantity(), null)
  assert.equal(button('초기 재고 입력'), undefined)
})

test('만료된 점주가 품목 상세를 열어도 만료 사유와 결제 링크를 확인할 수 있다', async context => {
  const expiredOwner = { ...owner, ownerContext: { entitlementState: 'INACTIVE' } }
  const render = await mount(context, { inventory(path) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/stock')) return ok(stock(0, 0))
    if (path.endsWith('/movements')) return ok({ stock: stock(0, 0), items: [] })
  } })

  await click('원두')
  await render(expiredOwner)

  assert.match(mountPoint.textContent, /이용권이 만료되어 이 업무의 등록·수정이 제한됩니다/)
  assert.equal(mountPoint.querySelector('a[href="/billing"]')?.textContent, '결제·환불로 이동')
  assert.equal(button('품목 수정'), undefined)
  assert.equal(button('초기 재고 입력'), undefined)
})

test('상세 현재고 재조회 성공으로 앞서 실패한 목록 행을 복구한다', async context => {
  let stockReads = 0
  const traceId = '00-0123456789abcdef0123456789abcdef-0123456789abcdef-02'
  await mount(context, { inventory(path) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/movements')) return rejected(500, 'INTERNAL_ERROR')
    if (path.endsWith('/stock')) {
      return ++stockReads <= 2
        ? Response.json({ code: 'INTERNAL_ERROR', message: '현재고를 조회하지 못했습니다.', traceId }, { status: 500 })
        : ok(stock(2, 8))
    }
  } })

  const quantity = mountPoint.querySelector('[data-field="quantity"]')
  assert.equal(quantity.querySelector('[role="alert"]').textContent, '조회 실패')
  const details = quantity.querySelector('details')
  assert.equal(details.open, false)
  await act(async () => details.querySelector('summary').click())
  assert.equal(details.open, true)
  assert.equal(details.querySelector('code').textContent, traceId)
  await click('원두')
  await click('현재고 다시 조회')
  assert.equal(rowQuantity(), '8g')
  assert.equal(quantity.querySelector('details'), null)
  assert.match(mountPoint.textContent, /현재고8g/)
})

test('열린 빈 이력이 초기 재고 0 저장 직후 사라지고 재조회에서 초기 이력 한 건이 표시된다', async context => {
  let initialized = false
  const requests = []
  const movement = { id: 61, type: 'INITIAL_STOCK', occurredAt: '2026-12-11T00:00:00Z', quantityDelta: 0 }
  await mount(context, { inventory(path, query, options) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/stock')) return ok(stock(0, 0))
    if (path.endsWith('/movements')) {
      requests.push(query.get('afterVersion'))
      return ok({ stock: stock(Number(initialized), 0), items: initialized ? [movement] : [] })
    }
    if (path.endsWith('/initial-stock')) {
      assert.equal(options.method, 'POST')
      assert.deepEqual(JSON.parse(options.body), { quantity: 0 })
      initialized = true
      return ok({ id: movement.id, stock: stock(1, 0) })
    }
  } })

  await click('원두')
  assert.match(mountPoint.textContent, /재고 변동 이력이 없습니다/)
  await click('초기 재고 입력')
  await act(async () => {
    const input = initialQuantity()
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(input, '0')
    input.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
  await click('초기 재고 저장')
  assert.match(mountPoint.textContent, /초기 재고를 기록했습니다/)
  assert.doesNotMatch(mountPoint.textContent, /재고 변동 이력이 없습니다/)
  assert.equal([...mountPoint.querySelectorAll('[aria-label="재고 변동 이력"] tbody tr')]
    .filter(row => row.textContent.includes('초기 재고')).length, 1)
  assert.deepEqual(requests, ['0', '0'])
})

test('화면을 연 뒤 초기 재고 저장이 이용권 만료로 거절되면 안내·결제 링크·추적 ID를 보이고 재저장을 막는다', async context => {
  let currentAccount = owner
  let writes = 0
  const render = await mount(context, { currentAccount: () => currentAccount, inventory(path, query, options) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/stock')) return ok(stock(0, 0))
    if (path.endsWith('/movements')) return ok({ stock: stock(0, 0), items: [] })
    if (path.endsWith('/initial-stock')) {
      writes++
      currentAccount = { ...owner, ownerContext: { entitlementState: 'INACTIVE' } }
      return rejected(403, 'ENTITLEMENT_REQUIRED', '이용권을 확인해 주세요.', 'qa-initial-stock-expired')
    }
  } })

  await click('원두')
  await click('초기 재고 입력')
  const input = initialQuantity()
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(input, '8')
    input.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
  await click('초기 재고 저장')
  await new Promise(resolve => setTimeout(resolve, 0))

  assert.match(mountPoint.textContent, /이용권이 만료되어/)
  assert.equal(mountPoint.querySelector('a[href="/billing"]')?.textContent, '결제·환불로 이동')
  assert.match(mountPoint.textContent, /qa-initial-stock-expired/)
  assert.equal(input.value, '8')
  assert.equal(input.disabled, true)
  assert.equal(button('초기 재고 저장').disabled, true)
  await act(async () => mountPoint.querySelector('form').requestSubmit())
  assert.equal(writes, 1)
})

test('점원 품목 현재고 변경 이력에 실사 조정과 다른 재고 변동을 표시한다', async context => {
  await mount(context, { account: staff, inventory(path) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/stock')) return ok(stock(3, 8))
    if (path.endsWith('/movements')) return ok({ stock: stock(3, 8), items: [
      { id: 61, type: 'STOCKTAKE_ADJUSTMENT', occurredAt: '2026-12-11T00:00:00Z', quantityDelta: 2 },
      { id: 62, type: 'SALE', occurredAt: '2026-12-11T00:01:00Z', quantityDelta: -1 },
    ] })
  } })

  await click('원두')
  assert.match(mountPoint.textContent, /판매/)
  assert.match(mountPoint.textContent, /실사 조정/)
  const rows = [...mountPoint.querySelectorAll('[aria-label="재고 변동 이력"] tbody tr')]
  assert.deepEqual(rows.map(row => row.cells[0].textContent), ['판매', '실사 조정'])
  assert.ok(rows.every(row => row.cells.length === 3))
})

test('점주는 품목 현재고 변경 이력에서 실사 조정도 확인할 수 있다', async context => {
  await mount(context, { inventory(path) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/stock')) return ok(stock(2, 7))
    if (path.endsWith('/movements')) return ok({ stock: stock(2, 7), items: [
      { id: 61, type: 'STOCKTAKE_ADJUSTMENT', occurredAt: '2026-12-11T00:00:00Z', quantityDelta: 2 },
    ] })
  } })

  await click('원두')
  assert.match(mountPoint.textContent, /실사 조정/)
})

test('화면 진입 후 이용권이 만료되면 이력 조회 거절이 공통 만료 안내로 전환된다', async context => {
  let expired = false
  await mount(context, {
    account: staff,
    currentAccount: () => ({ ...staff, entitlementActive: !expired,
      staffContext: { ...staff.staffContext } }),
    inventory(path) {
      if (path === itemsPath) return list()
      if (path === itemsPath + '/7') return ok(item)
      if (path.endsWith('/stock')) return ok(stock(1, 5))
      if (path.endsWith('/movements')) return rejected(403, 'ACCESS_DENIED')
    },
  })

  expired = true
  await click('원두')
  assert.equal(mountPoint.querySelector('h1')?.textContent, '이용권 확인 필요')
  assert.equal(button('원두'), undefined)
})

for (const revoked of [true, false]) {
  test(revoked ? '배정 회수로 점포 목록까지 404이면 공통 접근 안내를 표시한다'
    : '품목만 삭제된 404이면 상세 오류를 표시하고 목록과 다른 품목 접근을 유지한다', async context => {
    let deleted = false
    let probes = 0
    const other = { ...item, id: 8, name: '우유' }
    await mount(context, {
      account: staff,
      inventory(path, query) {
        if (path === itemsPath) {
          if (query.get('size') === '1') {
            probes += 1
            return revoked ? rejected(404, 'RESOURCE_NOT_FOUND') : ok({ items: [other], totalElements: 1 })
          }
          return ok({ items: [item, other], totalElements: 2 })
        }
        if (path === itemsPath + '/7') {
          return deleted ? rejected(404, 'RESOURCE_NOT_FOUND', '대상 품목을 찾을 수 없습니다.') : ok(item)
        }
        if (path === itemsPath + '/8') return ok(other)
        if (path.endsWith('/8/stock/movements')) return ok({ stock: { ...stock(1, 3), itemId: other.id }, items: [] })
        if (path.endsWith('/stock')) {
          return ok(path.endsWith('/8/stock') ? { ...stock(1, 3), itemId: other.id } : stock(1, 5))
        }
      },
    })

    deleted = true
    await click('원두')
    assert.equal(probes, 1)
    if (revoked) {
      assert.equal(mountPoint.querySelector('h1')?.textContent, '화면을 찾을 수 없음')
      assert.equal(button('원두'), undefined)
    } else {
      assert.equal(mountPoint.querySelector('h1')?.textContent, '품목·재고')
      assert.match(mountPoint.textContent, /대상 품목을 찾을 수 없습니다/)
      await act(async () => mountPoint.querySelector('dialog [aria-label="닫기"]').click())
      await click('우유')
      assert.match(mountPoint.textContent, /현재고3g/)
    }
  })
}

test('점주가 임계값 순서를 바로잡아 저장하면 상세에 기준 단위와 함께 표시한다', async context => {
  let detail = { ...item, shortageThreshold: 0, overstockThreshold: 10 }
  const writes = []
  await mount(context, { inventory(path, query, options) {
    if (path === itemsPath) return list()
    if (path.endsWith('/stock')) return ok(stock(0, 0))
    if (path.endsWith('/movements')) return ok({ stock: stock(0, 0), items: [] })
    if (path === itemsPath + '/7') {
      if (options.method === 'PUT') {
        writes.push(JSON.parse(options.body))
        detail = { ...detail, ...writes[0] }
      }
      return ok(detail)
    }
  } })
  await click('원두')
  await click('품목 수정')
  const low = mountPoint.querySelector('[name="shortageThreshold"]')
  const high = mountPoint.querySelector('[name="overstockThreshold"]')
  assert.equal(low.value, '0')
  assert.equal(high.value, '10')
  assert.equal(low.labels[0].textContent, '부족 기준 (g)')
  const unit = mountPoint.querySelector('[name="baseUnit"]')
  await selectOption(unit, 'ML')
  assert.equal(high.labels[0].textContent, '과잉 기준 (mL)')

  await change(low, '20')
  await click('변경 저장')
  assert.equal(writes.length, 0)
  assert.equal(low.value, '20')
  assert.equal(high.value, '10')
  assert.match(document.getElementById(low.getAttribute('aria-describedby')).textContent, /과잉 기준 이하/)
  await change(high, '30')
  await click('변경 저장')
  assert.equal(writes.length, 1)
  assert.equal(writes[0].shortageThreshold, 20)
  assert.equal(writes[0].overstockThreshold, 30)
  assert.match(mountPoint.textContent, /부족 기준20mL/)
  assert.match(mountPoint.textContent, /과잉 기준30mL/)
})

test('품목 수정 저장이 이용권 만료로 거절되면 기존 상세와 작성값을 유지한다', async context => {
  let writes = 0
  await mount(context, { inventory(path, query, options) {
    if (path === itemsPath) return list()
    if (path.endsWith('/stock')) return ok(stock(0, 0))
    if (path.endsWith('/movements')) return ok({ stock: stock(0, 0), items: [] })
    if (path === itemsPath + '/7') {
      if (options.method === 'PUT') {
        writes++
        return rejected(403, 'ENTITLEMENT_REQUIRED', '이용권을 확인해 주세요.', 'qa-trace-id')
      }
      return ok({ ...item, shortageThreshold: 10, overstockThreshold: 30 })
    }
  } })
  await click('원두')
  await click('품목 수정')
  const form = button('변경 저장').form
  await change(form.elements.namedItem('shortageThreshold'), '12')
  await change(form.elements.namedItem('overstockThreshold'), '36')
  await act(async () => form.requestSubmit())

  assert.equal(writes, 1)
  assert.match(mountPoint.textContent, /이용권 상태를 확인할 수 없어/)
  assert.match(mountPoint.textContent, /부족 기준10g/)
  assert.match(mountPoint.textContent, /과잉 기준30g/)
  assert.equal(button('품목 등록'), undefined)
  assert.equal(button('품목 수정'), undefined)
  assert.equal(button('품목 삭제'), undefined)
  assert.ok(mountPoint.contains(form), '저장이 거절돼도 수정 폼이 표시되어야 한다')
  assert.match(form.textContent, /이용권 상태를 확인할 수 없어/)
  assert.match(form.textContent, /요청 추적 ID: qa-trace-id/)
  assert.equal(mountPoint.querySelectorAll('[role="alert"]').length, 0)
  assert.equal(form.elements.namedItem('shortageThreshold').value, '12')
  assert.equal(form.elements.namedItem('overstockThreshold').value, '36')
  assert.equal(form.querySelector('fieldset').disabled, true)
  assert.equal(button('변경 저장').disabled, true)
  assert.equal(button('취소').disabled, false)

  await act(async () => form.requestSubmit())
  assert.equal(writes, 1)
})

test('품목 등록 저장이 이용권 만료로 거절되면 작성값을 유지하고 취소할 수 있다', async context => {
  const writes = []
  await mount(context, { inventory(path, query, options) {
    if (path !== itemsPath) return
    if (options.method === 'POST') {
      writes.push(JSON.parse(options.body))
      return rejected(403, 'ENTITLEMENT_REQUIRED', '이용권을 확인해 주세요.')
    }
    return ok({ items: [], totalElements: 0 })
  } })
  await click('품목 등록')
  const form = mountPoint.querySelector('form')
  await change(form.elements.namedItem('name'), '사과 주스')
  await change(form.elements.namedItem('shortageThreshold'), '4')
  await change(form.elements.namedItem('overstockThreshold'), '30')
  await selectOption(form.elements.namedItem('itemKind'), 'RETAIL')
  await selectOption(form.elements.namedItem('baseUnit'), 'EA')
  await act(async () => form.requestSubmit())

  assert.equal(writes.length, 1)
  assert.equal(writes[0].name, '사과 주스')
  assert.equal(writes[0].shortageThreshold, 4)
  assert.equal(writes[0].overstockThreshold, 30)
  assert.match(mountPoint.textContent, /이용권 상태를 확인할 수 없어/)
  assert.ok(mountPoint.contains(form), '저장이 거절돼도 등록 폼이 표시되어야 한다')
  assert.match(form.textContent, /이용권 상태를 확인할 수 없어/)
  assert.equal(mountPoint.querySelectorAll('[role="alert"]').length, 0)
  assert.equal(form.elements.namedItem('name').value, '사과 주스')
  assert.equal(form.elements.namedItem('shortageThreshold').value, '4')
  assert.equal(form.elements.namedItem('overstockThreshold').value, '30')
  assert.equal(form.querySelector('fieldset').disabled, true)
  assert.equal(form.querySelector('button[type="submit"]').disabled, true)
  assert.equal(button('취소').disabled, false)

  await act(async () => form.requestSubmit())
  assert.equal(writes.length, 1)
  await click('취소')
  assert.equal(mountPoint.contains(form), false)
  assert.equal(button('품목 등록'), undefined)
})

for (const editing of [false, true]) {
  test(`품목 ${editing ? '수정' : '등록'} 중 화면이 만료를 먼저 감지하면 작성값을 유지하고 저장을 막는다`, async context => {
    const expiredOwner = { ...owner, ownerContext: { entitlementState: 'INACTIVE' } }
    const render = await mount(context, { inventory(path, query, options) {
      if (options.method !== 'GET') return
      if (path === itemsPath) return list()
      if (path === itemsPath + '/7') return ok({ ...item, shortageThreshold: 10, overstockThreshold: 30 })
      if (path.endsWith('/stock')) return ok(stock(0, 0))
      if (path.endsWith('/movements')) return ok({ stock: stock(0, 0), items: [] })
    } })
    if (editing) await click('원두')
    await click(editing ? '품목 수정' : '품목 등록')
    const form = editing ? button('변경 저장').form : mountPoint.querySelector('form')
    await change(form.elements.namedItem('name'), '사과 주스')
    await change(form.elements.namedItem('shortageThreshold'), '12')
    await change(form.elements.namedItem('overstockThreshold'), '36')
    if (!editing) {
      await selectOption(form.elements.namedItem('itemKind'), 'RETAIL')
      await selectOption(form.elements.namedItem('baseUnit'), 'EA')
    }

    await render(expiredOwner)

    assert.ok(mountPoint.contains(form))
    assert.equal(form.elements.namedItem('name').value, '사과 주스')
    assert.equal(form.elements.namedItem('shortageThreshold').value, '12')
    assert.equal(form.elements.namedItem('overstockThreshold').value, '36')
    assert.match(form.querySelector('[role="alert"]')?.textContent ?? '', /이용권이 만료/)
    assert.equal(mountPoint.querySelectorAll('[role="alert"]').length, 1)
    assert.equal(form.querySelector('fieldset').disabled, true)
    assert.equal(form.querySelector('button[type="submit"]').disabled, true)
    await act(async () => form.dispatchEvent(new window.Event('submit', { bubbles: true, cancelable: true })))
    await click('취소')
    assert.equal(mountPoint.contains(form), false)
    assert.equal(button('품목 등록'), undefined)
    assert.equal(button('품목 수정'), undefined)
  })
}

test('품목 수정 폼을 연속 제출해도 PUT 요청을 한 번만 보낸다', async context => {
  const pending = Promise.withResolvers()
  let writes = 0
  await mount(context, { inventory(path, query, options) {
    if (path === itemsPath) return list()
    if (path.endsWith('/stock')) return ok(stock(0, 0))
    if (path.endsWith('/movements')) return ok({ stock: stock(0, 0), items: [] })
    if (path === itemsPath + '/7') {
      if (options.method === 'PUT') {
        writes++
        return pending.promise
      }
      return ok({ ...item, shortageThreshold: 10, overstockThreshold: 30 })
    }
  } })
  await click('원두')
  await click('품목 수정')
  const form = button('변경 저장').form
  await act(async () => {
    form.requestSubmit()
    form.requestSubmit()
  })

  assert.equal(writes, 1)
  await act(async () => pending.resolve(ok({ ...item, shortageThreshold: 10, overstockThreshold: 30 })))
  assert.match(mountPoint.textContent, /부족 기준10g/)
})

test('품목 필터와 상태 집계는 서버의 다음 페이지까지 포함하고 조회 실패를 정상으로 세지 않는다', async context => {
  const large = '9007199254740993'
  const pages = []
  const first = Array.from({ length: 100 }, (_, i) =>
    ({ ...item, id: i + 2, name: '원두' + i, shortageThreshold: 8, overstockThreshold: 8 }))
  const last = { ...item, id: 1, name: '브라질 ABC', shortageThreshold: large }
  let failed = true
  await mount(context, { inventory(path, query) {
    if (path === itemsPath) {
      pages.push([query.get('page'), query.get('size')])
      return ok({ items: query.get('page') === '0' ? first : [last], totalElements: 101 })
    }
    if (path.endsWith('/stock')) {
      const id = Number(path.split('/').at(-2))
      if (failed && id === 2) return rejected(500, 'INTERNAL_ERROR')
      const quantity = id === 1 ? '9007199254740992' : id === 2 ? 9 : 8
      return ok({ ...stock(1, quantity), itemId: id })
    }
  } })

  const counts = () => [...mountPoint.querySelectorAll('[aria-label="재고 현황"] strong')].map(el => el.textContent)
  assert.deepEqual(pages, [['0', '100'], ['1', '100']])
  assert.deepEqual(counts(), ['101개', '99개', '1개', '0개'])
  assert.match(mountPoint.textContent, /조회에 실패한 1개 품목/)
  await click('다음')
  await change(mountPoint.querySelector('input[type="search"]'), ' abc ')
  assert.ok(button(last.name))
  assert.equal(rowQuantity(), '9,007,199,254,740,992g')
  await selectOption(mountPoint.querySelector('[name="state"]'), 'normal')
  assert.match(mountPoint.textContent, /검색 조건에 맞는 품목이 없습니다/)
  await selectOption(mountPoint.querySelector('[name="state"]'), 'low')
  assert.ok(button(last.name))
  assert.equal(pages.length, 2)
  failed = false
  await click('다시 조회')
  assert.deepEqual(counts(), ['101개', '99개', '1개', '1개'])
  assert.ok(button(last.name))
  assert.doesNotMatch(mountPoint.textContent, /조회에 실패/)
})

test('거래 유형별 탭은 정정·취소를 섞지 않고 새 변동만 마지막 버전 이후로 이어 받는다', async context => {
  const queries = []
  const version = '9007199254740993'
  const movement = (id, type, quantityDelta) => ({
    id: String(9007199254740992n + BigInt(id)), type, quantityDelta, occurredAt: '2026-12-17T03:00:00Z',
  })
  const items = [movement(0, 'INITIAL_STOCK', 8), movement(1, 'RECEIPT', 5), movement(2, 'SALE', -2),
    movement(3, 'CONSUMPTION_ISSUE', -1), movement(4, 'OTHER_ISSUE', -1), movement(5, 'CORRECTION', 1),
    movement(6, 'CANCELLATION', -2), movement(7, 'STOCKTAKE_ADJUSTMENT', 2)]
  await mount(context, { inventory(path, query) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/stock')) return ok(stock(version, 10))
    if (path.endsWith('/movements')) {
      queries.push(query.get('afterVersion'))
      if (queries.length === 1) return ok({ stock: stock(version, 10), items })
      return ok({ stock: stock('9007199254740994', 9), items: [movement(8, 'SALE', -1)] })
    }
  } })
  const labels = () => [...mountPoint.querySelectorAll('[role="tabpanel"] tbody tr')].map(tr => tr.cells[0].textContent)
  await click('원두')
  assert.deepEqual(labels(), ['실사 조정', '취소', '정정', '폐기·분실 출고', '소비 출고', '판매', '입고', '초기 재고'])
  await click('입고')
  assert.deepEqual(labels(), ['입고'])
  await click('출고')
  assert.deepEqual(labels(), ['폐기·분실 출고', '소비 출고'])
  await click('판매')
  assert.deepEqual(labels(), ['판매'])
  assert.deepEqual(queries, ['0'])
  await click('새 변동 확인')
  assert.deepEqual(queries, ['0', version])
  assert.deepEqual(labels(), ['판매', '판매'])
  assert.equal(rowQuantity(), '9g')
  await click('전체')
  assert.equal(labels().length, 9)
})

test('등록 결과로 바로 상세를 열고 초기 재고 조회 전에 닫아도 목록에 수량 0을 표시한다', async context => {
  const pending = Promise.withResolvers()
  let creates = 0
  await mount(context, { inventory(path, query, options) {
    if (path === itemsPath && options.method === 'GET') return ok({ items: [], totalElements: 0 })
    if (path === itemsPath && options.method === 'POST') {
      creates++
      return ok({ ...item, ...JSON.parse(options.body) })
    }
    if (path.endsWith('/stock') || path.endsWith('/movements')) return pending.promise
  } })
  await click('품목 등록')
  const form = mountPoint.querySelector('dialog form')
  await change(form.elements.name, item.name)
  await selectOption(form.elements.itemKind, 'INGREDIENT')
  await selectOption(form.elements.baseUnit, 'G')
  await act(async () => form.requestSubmit())
  assert.equal(creates, 1)
  assert.equal(mountPoint.querySelector('dialog h2').textContent, item.name)
  await click('닫기')
  assert.equal(rowQuantity(), '0g')
  assert.doesNotMatch(mountPoint.textContent, /조회 중/)
})

test('점주가 삭제를 확인하면 상세를 닫고 남은 품목과 집계를 바로 갱신한다', async context => {
  let deletes = 0
  await mount(context, { inventory(path, query, options) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7' && options.method === 'DELETE') {
      deletes++
      return new Response(null, { status: 204 })
    }
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/stock')) return ok(stock(0, 0))
    if (path.endsWith('/movements')) return ok({ stock: stock(0, 0), items: [] })
  } })
  await click('원두')
  assert.ok(button('초기 재고 입력'))
  assert.equal(mountPoint.querySelector('dialog a[href*="stocktakes"]'), null)
  await click('품목 삭제')
  assert.equal(deletes, 0)
  await dialogs.accept()
  assert.equal(deletes, 1)
  assert.equal(mountPoint.querySelector('dialog[open]'), null)
  assert.equal(mountPoint.querySelector('[aria-label="재고 현황"] strong').textContent, '0개')
  assert.match(mountPoint.textContent, /표시할 활성 품목이 없습니다/)
})
