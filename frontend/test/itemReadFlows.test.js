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

const itemsPath = '/api/stores/21/items'
const item = { id: 7, name: '원두', baseUnit: 'G', itemKind: 'INGREDIENT' }
const owner = { accountId: 1, role: 'OWNER', ownerContext: { entitlementState: 'ACTIVE' } }
const staff = { accountId: 2, role: 'STAFF', entitlementActive: true, staffContext: { storeId: 21, canViewDashboard: false } }
const stock = (version, quantity) => ({ itemId: item.id, unit: item.baseUnit, version, quantity })
const ok = data => Response.json({ code: 'SUCCESS', data })
const rejected = (status, code, message = code) => Response.json({ code, message }, { status })
const list = () => ok({ items: [item], totalElements: 1 })
const mountPoint = document.getElementById('root')

/** 실제 화면과 세션을 사용하고, 테스트가 제어해야 하는 API 응답만 대체한다. */
async function mount(context, { account = owner, currentAccount = () => account, inventory }) {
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
    await act(async () => root.render(view))
  }
  await render(account)
  return render
}

function button(label) {
  return [...mountPoint.querySelectorAll('button')].find(element => element.textContent.trim() === label)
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

const rowQuantity = () => mountPoint.querySelector('tbody tr td:nth-child(2)')?.textContent
const initialQuantity = () => mountPoint.querySelector('input[name="quantity"]')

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
  await click('변동 이력 보기')
  assert.match(mountPoint.textContent, /현재고 5 G/)
  await act(async () => delayedStock.resolve(ok(stock(0, 0))))
  assert.match(mountPoint.textContent, /현재고 5 G/)
  assert.equal(rowQuantity(), '5')
  assert.equal(initialQuantity(), null)
})

test('상세 현재고 재조회 성공으로 앞서 실패한 목록 행을 복구한다', async context => {
  let stockReads = 0
  await mount(context, { inventory(path) {
    if (path === itemsPath) return list()
    if (path === itemsPath + '/7') return ok(item)
    if (path.endsWith('/stock')) {
      return ++stockReads <= 2 ? rejected(500, 'INTERNAL_ERROR') : ok(stock(2, 8))
    }
  } })

  assert.equal(rowQuantity(), '조회 실패')
  await click('원두')
  await click('현재고 다시 조회')
  assert.equal(rowQuantity(), '8')
  assert.match(mountPoint.textContent, /현재고 8 G/)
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
  await click('변동 이력 보기')
  assert.match(mountPoint.textContent, /재고 변동 이력이 없습니다/)
  await act(async () => {
    const input = initialQuantity()
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(input, '0')
    input.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
  await click('초기 재고 저장')
  assert.match(mountPoint.textContent, /초기 재고를 기록했습니다/)
  assert.doesNotMatch(mountPoint.textContent, /재고 변동 이력이 없습니다/)
  await click('변동 이력 보기')
  assert.equal([...mountPoint.querySelectorAll('[aria-label="재고 변동 이력"] tbody tr')]
    .filter(row => row.textContent.includes('초기 재고')).length, 1)
  assert.deepEqual(requests, ['0', '0'])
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
  await click('변동 이력 보기')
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
  await click('변동 이력 보기')
  assert.match(mountPoint.textContent, /실사 조정/)
})

test('화면 진입 후 이용권이 만료되면 이력 조회 거절이 공통 만료 안내로 전환된다', async context => {
  let expired = false
  await mount(context, {
    account: staff,
    currentAccount: () => ({ ...staff, entitlementActive: !expired }),
    inventory(path) {
      if (path === itemsPath) return list()
      if (path === itemsPath + '/7') return ok(item)
      if (path.endsWith('/stock')) return ok(stock(1, 5))
      if (path.endsWith('/movements')) return rejected(403, 'ACCESS_DENIED')
    },
  })

  await click('원두')
  expired = true
  await click('변동 이력 보기')
  assert.equal(mountPoint.querySelector('h1')?.textContent, '이용권 만료')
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
      assert.equal(mountPoint.querySelector('h1')?.textContent, '품목·현재고')
      assert.match(mountPoint.textContent, /대상 품목을 찾을 수 없습니다/)
      await click('우유')
      assert.match(mountPoint.textContent, /현재고 3 G/)
    }
  })
}

test('점주가 임계값 순서를 바로잡아 저장하면 상세에 기준 단위와 함께 표시한다', async context => {
  let detail = { ...item, shortageThreshold: 0, overstockThreshold: 10 }
  const writes = []
  await mount(context, { inventory(path, query, options) {
    if (path === itemsPath) return list()
    if (path.endsWith('/stock')) return ok(stock(0, 0))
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
  assert.equal(low.labels[0].textContent, '부족 기준 (G)')
  const unit = mountPoint.querySelector('[name="baseUnit"]')
  await selectOption(unit, 'ML')
  assert.equal(high.labels[0].textContent, '과잉 기준 (ML)')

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
  assert.match(mountPoint.textContent, /부족 기준20 ML/)
  assert.match(mountPoint.textContent, /과잉 기준30 ML/)
})

test('품목 수정 저장이 이용권 만료로 거절되면 기존 상세와 작성값을 유지한다', async context => {
  let writes = 0
  await mount(context, { inventory(path, query, options) {
    if (path === itemsPath) return list()
    if (path.endsWith('/stock')) return ok(stock(0, 0))
    if (path === itemsPath + '/7') {
      if (options.method === 'PUT') {
        writes++
        return rejected(403, 'ENTITLEMENT_REQUIRED', '이용권을 확인해 주세요.')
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
  assert.match(mountPoint.textContent, /이용권을 확인해 주세요/)
  assert.match(mountPoint.textContent, /부족 기준10 G/)
  assert.match(mountPoint.textContent, /과잉 기준30 G/)
  assert.equal(button('품목 등록'), undefined)
  assert.equal(button('품목 수정'), undefined)
  assert.equal(button('품목 삭제'), undefined)
  assert.ok(mountPoint.contains(form), '저장이 거절돼도 수정 폼이 표시되어야 한다')
  assert.match(form.querySelector('[role="alert"]')?.textContent ?? '', /이용권을 확인해 주세요/)
  assert.equal(mountPoint.querySelectorAll('[role="alert"]').length, 1)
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
  assert.match(mountPoint.textContent, /이용권을 확인해 주세요/)
  assert.ok(mountPoint.contains(form), '저장이 거절돼도 등록 폼이 표시되어야 한다')
  assert.match(form.querySelector('[role="alert"]')?.textContent ?? '', /이용권을 확인해 주세요/)
  assert.equal(mountPoint.querySelectorAll('[role="alert"]').length, 1)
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
  assert.match(mountPoint.textContent, /부족 기준10 G/)
})
