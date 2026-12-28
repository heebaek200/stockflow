import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { join } from 'node:path'
import { getStoreAccent } from '../src/components/three/sceneLayout.js'
import { getStoreCityLayout, OVERVIEW_ELEVATION } from '../src/components/three/storeCityLayout.js'
import { mockItems } from './items.mjs'

const storePath = '/api/stores/21'
const codes = ['STORE_REGISTRATION', 'ITEM_SETUP', 'INITIAL_STOCK', 'REORDER_SETTINGS', 'ALERT_SETTINGS']
const overviewSlope = Math.tan(OVERVIEW_ELEVATION)

/** 점포·권한 변경은 브라우저 검사 한 건의 메모리에만 적용한다. 비밀번호는 기록하지 않는다. */
async function managementFixture({ page, origin, owner }) {
  const stores = [
    { id: 21, name: '모닝베이크 성수점', areaCode: '1120065000', salesBand: '3천만~5천만', sizeBand: '20~30평' },
    { id: 22, name: '모닝베이크 연남점' }, { id: 23, name: '모닝베이크 한남점' },
  ]
  const staff = [
    { id: 10, storeId: 21, displayName: '박서준', loginId: 'seongsu01', assignmentActive: true, canViewDashboard: true, canCorrectReceipt: false },
    { id: 9, storeId: 22, displayName: '이지수', loginId: 'yeonnam01', assignmentActive: true, canViewDashboard: false, canCorrectReceipt: true },
    { id: 8, storeId: 21, displayName: '김현우', loginId: 'seongsu02', assignmentActive: false, canViewDashboard: false, canCorrectReceipt: false },
  ]
  const settings = {
    'settings/stock-alerts': { headerEnabled: true, emailEnabled: false, dailySendAt: '09:00' },
    'settings/seasons': { seasons: [] },
    'items/89/reorder-settings': { lookbackDays: 28, coverageDays: 7, forecastBasis: 'DAILY_AVERAGE',
      leadTimeDays: 2, shelfLifeDays: 30, safetyStockBasis: 'DAILY_CONSUMPTION_PERCENT', safetyStockRate: 0.4,
      minimumOrderQuantity: 500, orderMultiple: 500 },
    'items/100/turnover-settings': { templateCode: 'NET_SALES', customFormula: null },
  }
  const steps = codes.map((stepCode, i) => ({ stepCode, completedAt: i < 3 ? '2026-12-16T09:00:00+09:00' : null }))
  const state = { account: { ...owner, entitlementActive: true }, stores, staff, settings, writes: [] }
  const items = await mockItems(page, origin)
  const pattern = origin + '/api/**'
  const mock = route => {
    const request = route.request()
    const { pathname, searchParams } = new URL(request.url())
    const method = request.method()
    const reply = data => route.fulfill({ json: { code: 'SUCCESS', data } })
    const done = () => route.fulfill({ status: 204 })
    const list = values => reply({ items: values, totalElements: values.length, page: 0, size: 100 })
    if (pathname === '/api/auth/me') return reply(state.account)
    if (method !== 'GET') state.writes.push(method + ' ' + pathname)
    if (pathname === '/api/stores') {
      if (method === 'GET') return list(stores)
      const created = { ...request.postDataJSON(), id: 24 }
      stores.push(created)
      return reply(created)
    }
    if (pathname === storePath) {
      if (method === 'PUT') Object.assign(stores[0], request.postDataJSON())
      return reply(stores[0])
    }
    const store = stores.find(candidate => pathname === `/api/stores/${candidate.id}`)
    if (method === 'GET' && store) return reply(store)
    const checklistStore = stores.find(store => pathname === `/api/stores/${store.id}/onboarding`)
    if (method === 'GET' && checklistStore) return reply({ storeId: checklistStore.id, steps })
    if (pathname.startsWith(storePath + '/onboarding')) {
      if (method === 'PUT') steps.find(row => row.stepCode === pathname.split('/')[5]).completedAt = '2026-12-17T06:30:00Z'
      return reply({ storeId: 21, steps })
    }
    const key = pathname.slice(storePath.length + 1)
    if (pathname.startsWith(storePath + '/') && Object.hasOwn(settings, key)) {
      if (method === 'PUT') settings[key] = request.postDataJSON()
      return reply(settings[key])
    }
    if (pathname === '/api/staff') {
      const storeId = searchParams.get('storeId')
      if (method === 'GET') return list(staff.filter(row => !storeId || String(row.storeId) === storeId))
      const { password, ...fields } = request.postDataJSON()
      const created = { ...fields, id: 11, assignmentActive: true }
      staff.unshift(created)
      return reply(created)
    }
    if (pathname.startsWith('/api/staff/')) {
      if (pathname.endsWith('/password')) return done()
      const index = staff.findIndex(row => String(row.id) === pathname.split('/')[3])
      if (index < 0) return route.fallback()
      if (method === 'PUT') return reply(Object.assign(staff[index], request.postDataJSON(), { assignmentActive: true }))
      if (pathname.endsWith('/assignment')) Object.assign(staff[index], { assignmentActive: false, canViewDashboard: false, canCorrectReceipt: false })
      else staff.splice(index, 1)
      return done()
    }
    return route.fallback()
  }
  await page.route(pattern, mock)
  // 기본 검사는 CDN 장애 시의 대체 동선을 확인한다. 지정한 로컬 모듈이 있으면 실제 장면도 확인한다.
  const three = 'https://cdn.jsdelivr.net/npm/three@0.187.0/build/three.*.js'
  const localModule = async route => {
    const name = new URL(route.request().url()).pathname.split('/').at(-1)
    if (!state.scene || !['three.core.js', 'three.module.js'].includes(name)) return route.abort()
    const path = join(process.env.UI_TEST_THREE_BUILD, name)
    const options = { contentType: 'text/javascript', headers: { 'Access-Control-Allow-Origin': origin } }
    if (name === 'three.module.js') {
      await state.sceneLoad
      return route.fulfill({ ...options, path })
    }
    const core = await readFile(path, 'utf8')
    // 실제 렌더링 직전에 각 점포의 외벽과 받침대에 적용된 재질을 기록한다.
    return route.fulfill({ ...options, body: core + `
      Scene.prototype.onBeforeRender = function (renderer, scene, camera) {
        const direction = camera.getWorldDirection(new Vector3()).toArray();
        const frame = { position: camera.position.toArray(), direction, height: camera.top - camera.bottom,
          orthographic: camera.isOrthographicCamera };
        window.__storeCamera = frame;
        window.__storeCameraTrace?.push(frame);
        const models = [];
        const empty = [];
        const plots = [];
        let blocks = 0;
        let edges = 0;
        let backCorners = 0;
        let litPools = 0;
        let litSceneryWindows = 0;
        const lit = material => material?.emissiveIntensity > 0 && material.emissive.getHex() !== 0;
        const scenerySizes = new Set();
        const statueTypes = new Set();
        const statueColors = new Set();
        let joinedParks = 0;
        this.traverse(group => {
          if (group.name === 'store-city-block') blocks++;
          if (group.name === 'store-city-edge' && group.children.length > 1) edges++;
          if (group.name === 'store-city-back-corners') {
            const scenery = [...group.children, ...group.parent.children.filter(part => part.name === 'store-city-joined-park')];
            if (scenery.some(part => part.position.x < 0) && scenery.some(part => part.position.x > 0)) backCorners++;
          }
          if (group.name === 'store-city-lamp-pool' && group.material.visible) litPools++;
          if (group.name === 'store-city-window' && lit(group.material)) litSceneryWindows++;
          if (group.name === 'store-city-plot') {
            const plot = { occupied: group.children.some(child => child.userData.storeId),
              windows: 0, litWindows: 0, litLamps: 0, litPools: 0 };
            group.traverse(part => {
              if (part.name === 'store-city-window') {
                plot.windows++;
                if (lit(part.material)) plot.litWindows++;
              }
              if (part.name === 'store-city-lamp' && lit(part.material)) plot.litLamps++;
              if (part.name === 'store-city-lamp-pool' && part.material.visible) plot.litPools++;
            });
            plots.push(plot);
          }
          if (group.name === 'store-city-low-building') scenerySizes.add(group.userData.bays);
          if (group.name === 'store-city-joined-park' && group.parent.name === 'store-city-plot') joinedParks++;
          if (group.name === 'store-city-bird-statue' || group.name === 'store-city-horse-statue') {
            statueTypes.add(group.name.split('-')[2]);
            group.traverse(part => { if (part.isMesh) statueColors.add(part.material.color.getHexString()); });
          }
          if (group.userData.storeId) models.push(group);
          if (group.name === 'vacant-store-model') empty.push(group);
        });
        window.__storeMaterials ??= Object.fromEntries(models
          .map(group => [group.userData.storeId, {
            wall: group.getObjectByName('walls').material.color.getHexString(),
            platform: group.getObjectByName('platform').material.color.getHexString(),
            platformShape: group.getObjectByName('platform').geometry.type,
          }]));
        function describe(group) {
          const roof = group.getObjectByName('roof').getWorldPosition(new Vector3()).project(camera);
          return { id: group.userData.storeId,
            worldX: group.getWorldPosition(new Vector3()).x,
            x: (roof.x + 1) / 2, y: (1 - roof.y) / 2,
            wall: group.getObjectByName('walls').material.color.getHexString(),
            lit: lit(group.getObjectByName('store-window').material),
            hasSign: group.children.some(child => child.material?.map) };
        }
        window.__storeCity = { blocks, edges, backCorners, litPools, scenerySizes: [...scenerySizes].sort(),
          plots, litSceneryWindows, joinedParks, statueTypes: [...statueTypes].sort(), statueColors: [...statueColors],
          models: models.map(describe), empty: empty.map(describe) };
      };
    ` })
  }
  await page.route(three, localModule)
  state.dispose = async () => {
    await page.unroute(three, localModule)
    await page.unroute(pattern, mock)
    await items.dispose()
  }
  return state
}

async function readStoreMaterials(page) {
  await page.waitForFunction(() => window.__storeMaterials?.['21'])
  return page.evaluate(() => window.__storeMaterials)
}

/** CDN 응답을 받기 전 카드 선택과 응답 후 장면으로 이어지는 키보드 진입을 확인한다. */
async function checkLoadingStoreKeyboard(page, origin, state, openKey) {
  const load = Promise.withResolvers()
  state.sceneLoad = load.promise
  const selected = index => page.getByRole('button', {
    name: state.stores[index].name + ' 선택', exact: true, pressed: true,
  })
  const scene = page.locator('.scene-canvas')
  const register = page.getByRole('link', { name: '점포 등록', exact: true })
  const hasFocus = locator => locator.evaluate(node => node === document.activeElement)
  try {
    await page.goto(origin + '/stores')
    await page.locator('#store-keyboard-help').waitFor()
    assert.equal(await scene.count(), 0)
    await register.focus()
    for (const key of ['ArrowRight', 'Home', 'End', 'd']) await page.keyboard.press(key)
    assert.ok(await hasFocus(register))
    assert.equal(await page.locator('.store-choice[data-selected="true"]').count(), 0)
    await register.evaluate(node => node.blur())

    await page.keyboard.press('ArrowRight')
    await selected(1).waitFor()
    await page.keyboard.press('End')
    await selected(state.stores.length - 1).waitFor()
    await page.keyboard.press('Home')
    await selected(0).waitFor()
    await page.keyboard.press('d')
    await selected(1).waitFor()
    assert.equal(await scene.count(), 0)
    if (openKey === 'Space') {
      await selected(1).click()
      await register.focus()
    }
  } finally {
    load.resolve()
    delete state.sceneLoad
  }

  await scene.waitFor()
  assert.match(await scene.getAttribute('aria-label'), /점포 ID 22/)
  const panel = page.getByRole('complementary', { name: '선택한 점포 정보' })
  if (openKey === 'Space') {
    assert.ok(await hasFocus(register))
    await page.locator('.scene-store-name[data-selected]:visible').waitFor()
    assert.equal(await panel.count(), 0)
    await scene.focus()
  }
  await panel.getByRole('heading', { name: state.stores[1].name, exact: true }).waitFor()
  assert.ok(await hasFocus(scene))
  await selected(1).waitFor()
  await page.keyboard.press(openKey)
  await page.waitForURL('**/stores/22/onboarding')
  await page.getByText('3/5 완료').waitFor()
}

/** 3D 응답 전 첫 키보드 선택과 외부 초점 이동을 확인한다. */
async function checkLoadingStoreKeyboardFocus(page, origin, state, leaveSelection) {
  const load = Promise.withResolvers()
  state.sceneLoad = load.promise
  const scene = page.locator('.scene-canvas')
  const store = state.stores.at(-1)
  const selected = page.getByRole('button', { name: store.name + ' 선택', exact: true, pressed: true })
  const register = page.getByRole('link', { name: '점포 등록', exact: true })
  const hasFocus = locator => locator.evaluate(node => node === document.activeElement)
  try {
    await page.goto(origin + '/stores')
    await page.locator('#store-keyboard-help').waitFor()
    assert.ok(await page.evaluate(() => document.activeElement === document.body))
    await page.keyboard.press('End')
    await selected.waitFor()
    if (leaveSelection) {
      for (let tabs = 0; tabs < 20 && !await hasFocus(register); tabs++) {
        await page.keyboard.press('Tab')
      }
      assert.ok(await hasFocus(register), 'Tab으로 점포 등록 링크에 초점을 옮긴다')
    }
    assert.equal(await scene.count(), 0)
  } finally {
    load.resolve()
    delete state.sceneLoad
  }

  await scene.waitFor()
  await selected.waitFor()
  assert.ok((await scene.getAttribute('aria-label')).includes('점포 ID ' + store.id))
  const panel = page.getByRole('complementary', { name: '선택한 점포 정보' })
  if (leaveSelection) {
    assert.ok(await hasFocus(register))
    assert.equal(await panel.count(), 0, '외부로 초점을 옮기면 로딩 후에도 정보창이 닫혀 있다')
  } else {
    await panel.getByRole('heading', { name: store.name, exact: true }).waitFor()
    assert.ok(await hasFocus(scene))
  }
}

/** 장면 바깥의 첫 이동 키와 장면 안의 이동·열기 키를 실제 포커스로 확인한다. */
async function checkStoreKeyboard(page, scene, stores) {
  const selected = index => page.getByRole('button', { name: stores[index].name + ' 선택', exact: true })
    .evaluate(node => node.getAttribute('aria-pressed') === 'true')
  const hasSceneFocus = () => scene.evaluate(node => node === document.activeElement)
  const blurScene = () => scene.evaluate(node => node.blur())
  const pressAndCheck = async (key, index) => {
    await page.keyboard.press(key)
    assert.ok(await hasSceneFocus(), key + ' 포커스')
    assert.ok(await selected(index), key + ' 점포 선택')
  }

  await page.keyboard.press('Control+ArrowRight')
  assert.equal(await hasSceneFocus(), false)
  assert.equal(await page.locator('.store-choice[data-selected="true"]').count(), 0)

  const register = page.getByRole('link', { name: '점포 등록', exact: true })
  await register.focus()
  for (const key of ['ArrowRight', 'Home', 'End', 'd']) await page.keyboard.press(key)
  assert.ok(await register.evaluate(node => node === document.activeElement))
  assert.equal(await page.locator('.store-choice[data-selected="true"]').count(), 0)
  await register.evaluate(node => node.blur())

  await pressAndCheck('d', 1)
  await blurScene()
  await pressAndCheck('Home', 0)
  await blurScene()
  for (const [key, index] of [['ArrowRight', 1], ['ArrowDown', 2], ['ArrowLeft', 1], ['ArrowUp', 0]]) {
    await pressAndCheck(key, index)
    await blurScene()
  }
  await pressAndCheck('End', stores.length - 1)
  await blurScene()
  await pressAndCheck('Home', 0)
  for (const [key, index] of [['d', 1], ['S', 2], ['a', 1], ['W', 0]]) {
    await pressAndCheck(key, index)
  }

  const overview = page.getByRole('button', { name: '전체 보기', exact: true })
  const panel = page.getByRole('complementary', { name: '선택한 점포 정보' })
  const positions = await page.evaluate(() => window.__storeCity.models.map(model => model.worldX))
  const settleOn = index => page.waitForFunction(x => Math.abs(window.__storeCamera.position[0] - x - 1.25) < 0.001,
    positions[index])
  await overview.waitFor()
  await settleOn(0)
  const front = await page.evaluate(() => {
    window.__storeCameraTrace = []
    return window.__storeCamera
  })
  await pressAndCheck('ArrowRight', 1)
  await settleOn(1)
  const travel = await page.evaluate(() => {
    const frames = window.__storeCameraTrace
    delete window.__storeCameraTrace
    return frames
  })
  assert.ok(travel.length > 1)
  assert.ok(travel.every(frame => frame.direction.every((component, i) => Math.abs(component - front.direction[i]) < 0.003)
    && Math.abs(frame.height - front.height) < 0.005))
  await panel.getByRole('heading', { name: stores[1].name }).waitFor()
  await page.keyboard.press('Escape')
  await panel.waitFor({ state: 'hidden' })
  await overview.waitFor({ state: 'hidden' })
  await page.waitForFunction(slope => {
    const { orthographic, direction } = window.__storeCamera
    return orthographic && Math.abs(direction[0]) < 0.005 && Math.abs(direction[1] - slope * direction[2]) < 0.005
  }, overviewSlope)
  await pressAndCheck('Home', 0)
  await panel.getByRole('heading', { name: stores[0].name }).waitFor()
  await panel.getByRole('button', { name: '점포 열기' }).focus()
  await panel.waitFor()
  await register.focus()
  await panel.waitFor({ state: 'hidden' })
  await register.blur()
  await page.getByRole('button', { name: stores[1].name + ' 선택', exact: true }).click()
  await panel.getByRole('heading', { name: stores[1].name }).waitFor()
  assert.equal(await page.locator('.scene-store-name[data-selected]').textContent(), stores[1].name)
  await scene.focus()
  await pressAndCheck('Home', 0)
}

/** Projects actual model roofs to canvas coordinates and uses browser pointer input. */
async function checkStoreCity(page, origin, state, width, shot) {
  const original = [...state.stores]
  const scene = page.locator('.scene-canvas')
  const overview = page.getByRole('button', { name: '전체 보기', exact: true })
  const panel = page.getByRole('complementary', { name: '선택한 점포 정보' })
  const selected = page.locator('.store-choice[data-selected="true"]')
  const touch = width <= 390 && await page.context().newCDPSession(page)
  const viewport = page.viewportSize()
  async function waitForOverview() {
    const bounds = await scene.boundingBox()
    const height = getStoreCityLayout(bounds.width / bounds.height).height
    return page.waitForFunction(({ expectedHeight, slope }) => {
      const direction = window.__storeCamera?.direction
      return direction && Math.abs(direction[0]) < 0.005 && Math.abs(direction[1] - slope * direction[2]) < 0.005
        && Math.abs(window.__storeCamera.height - expectedHeight) < 0.01
    }, { expectedHeight: height, slope: overviewSlope })
  }
  async function pointAt({ x, y }) {
    assert.ok(x > 0 && x < 1 && y > 0 && y < 1, '모델이 캔버스 전체 보기 안에 있다')
    const bounds = await scene.boundingBox()
    const point = { x: bounds.x + x * bounds.width, y: bounds.y + y * bounds.height }
    if (touch) {
      await touch.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [point] })
      await touch.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
    } else {
      await page.mouse.click(point.x, point.y)
    }
  }
  async function checkZoomTouch(width, height) {
    await page.setViewportSize({ width, height })
    const [first, second, third] = state.stores
    const previous = page.getByRole('button', { name: '이전 점포', exact: true })
    const next = page.getByRole('button', { name: '다음 점포', exact: true })
    const open = panel.getByRole('button', { name: '점포 열기', exact: true })
    const positionOf = store => page.evaluate(id => window.__storeCity.models.find(model => model.id === id), String(store.id))
    const cameraHeight = () => page.evaluate(() => window.__storeCamera.height)
    const centerScene = () => scene.evaluate(node => node.scrollIntoView({ block: 'center' }))
    async function expectSelection({ id, name }) {
      await panel.getByRole('heading', { name, exact: true }).waitFor()
      await page.getByRole('button', { name: name + ' 선택', exact: true, pressed: true }).waitFor()
      assert.match(await scene.getAttribute('aria-label'), new RegExp(`점포 ID ${id}$`))
      assert.equal(new URL(page.url()).pathname, '/stores')
    }
    async function drag(points) {
      await touch.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [points[0]] })
      for (const point of points.slice(1)) {
        await touch.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [point] })
      }
      await touch.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
    }
    async function tapControl(control) {
      await control.scrollIntoViewIfNeeded()
      const bounds = await control.boundingBox()
      assert.ok(bounds.width >= 44 && bounds.height >= 44)
      const point = { x: bounds.x + bounds.width / 2, y: bounds.y + bounds.height / 2 }
      assert.ok(await control.evaluate((node, { x, y }) => node.contains(document.elementFromPoint(x, y)), point))
      await drag([point])
    }
    async function swipe(dx, dy) {
      await centerScene()
      const bounds = await scene.boundingBox()
      const x = bounds.x + bounds.width / 2
      const y = bounds.y + bounds.height / 2
      await drag(Array.from({ length: 7 }, (_, step) => ({ x: x + dx * step / 6, y: y + dy * step / 6 })))
    }

    await page.goto(origin + '/stores')
    await scene.waitFor()
    await centerScene()
    await waitForOverview()
    const wideHeight = await cameraHeight()
    await next.waitFor({ state: 'hidden' })
    await pointAt(await positionOf(first))
    await expectSelection(first)
    await panel.getByText('서울특별시 성동구 성수1가제1동', { exact: true }).waitFor()
    await panel.getByText('첫 설정 2단계 남음', { exact: true }).waitFor()
    await next.waitFor()
    assert.ok(await previous.isDisabled())
    await page.waitForFunction(wide => window.__storeCamera.height < wide * 0.6, wideHeight)
    const assertSeparate = async () => {
      const frame = await scene.boundingBox()
      const button = await open.boundingBox()
      assert.ok(button.y >= frame.y + frame.height, `${width}×${height} 점포 열기와 장면 분리`)
    }
    await assertSeparate()
    // 확대된 첫 점포와 같은 열의 앞쪽 점포 지붕을 눌러도 선택은 유지된다.
    const focusedX = (await positionOf(first)).worldX + 1.25
    await page.waitForFunction(x => Math.abs(window.__storeCamera.position[0] - x) < 0.001, focusedX)
    await pointAt(await positionOf(state.stores[3]))
    await expectSelection(first)
    await tapControl(next)
    await expectSelection(second)
    await swipe(-112, 0)
    await expectSelection(third)
    await assertSeparate()
    assert.equal(await panel.locator('.store-focus-area').count(), 0)
    assert.ok(await cameraHeight() < wideHeight * 0.6)
    await tapControl(previous)
    await expectSelection(second)
    await swipe(-112, 0)
    await expectSelection(third)
    await swipe(112, 0)
    await expectSelection(second)
    await swipe(16, 0)
    await expectSelection(second)

    const scrollY = await page.evaluate(() => window.scrollY)
    await swipe(0, -100)
    await page.waitForFunction(y => window.scrollY > y + 10, scrollY)
    await expectSelection(second)

    // 장면에서 시작한 드래그가 장면 아래의 열기 버튼에서 끝나도 진입하지 않는다.
    await open.scrollIntoViewIfNeeded()
    const button = await open.boundingBox()
    const bottom = await scene.boundingBox()
    const destination = { x: button.x + button.width / 2, y: button.y + button.height / 2 }
    const start = { x: destination.x - 110, y: bottom.y + bottom.height - 14 }
    assert.ok(await page.evaluate(({ x, y }) => document.elementFromPoint(x, y)?.matches('.scene-canvas'), start))
    await drag([start, { x: start.x + 50, y: start.y }, { x: destination.x, y: start.y }, destination])
    await expectSelection(first)

    if (width === 600) {
      await page.keyboard.press('End')
      await expectSelection(state.stores[6])
      assert.ok(await next.isDisabled())
      await swipe(112, 0)
      await expectSelection(state.stores[5])
      assert.equal(await page.locator('.scene-block-controls [role="status"]').textContent(), '1 / 2 판')
      assert.ok(await cameraHeight() < wideHeight * 0.6)
    }

    await overview.click()
    await panel.waitFor({ state: 'hidden' })
    await next.waitFor({ state: 'hidden' })
    await centerScene()
    await waitForOverview()
    await pointAt(await positionOf(third))
    await expectSelection(third)
    await assertSeparate()
    await open.click()
    await page.waitForURL(`**/stores/${third.id}/onboarding`)
    await page.getByText('3/5 완료', { exact: true }).waitFor()
    console.log(`${width}×${height} 지붕 터치·확대·화살표·스와이프·점포 열기 검증 통과`)
  }
  const createStores = count => Array.from({ length: count }, (_, index) =>
    original[index] ?? { id: 21 + index, name: '배치 테스트점 ' + (index + 1) })
  try {
    if (touch) {
      await page.setViewportSize({ width, height: 667 })
      await touch.send('Emulation.setTouchEmulationEnabled', { enabled: true })
    }
    if (width === 390) {
      state.stores.splice(0, state.stores.length, ...createStores(7))
      await checkZoomTouch(600, 667)
      state.stores[0] = { ...original[0], name: '모닝베이크 성수역 부근에서 가장 긴 이름의 직영 점포 이름 확인용 성수점' }
      await checkZoomTouch(640, 667)
      await checkZoomTouch(568, 320)
      await page.setViewportSize({ width, height: 667 })
    }
    for (const count of [1, 3, 6, 7]) {
      const stores = createStores(count)
      state.stores.splice(0, state.stores.length, ...stores)
      await page.goto(origin + '/stores')
      await scene.waitFor()
      await waitForOverview()
      const city = await page.evaluate(() => window.__storeCity)
      const firstBlock = stores.slice(0, 6)
      assert.equal(city.blocks, 1)
      assert.equal(city.edges, 1)
      assert.equal(city.backCorners, 6)
      assert.deepEqual(city.scenerySizes, [2, 3])
      assert.deepEqual(city.statueTypes, ['bird', 'horse'])
      assert.deepEqual(city.statueColors, ['8b8b8b'])
      assert.ok(city.joinedParks >= 2)
      assert.deepEqual(await page.locator('.scene-store-name:visible').allTextContents(), firstBlock.map(store => store.name))
      if (count === 3) await shot('store-city-day')
      assert.equal(city.empty.length, 6 - firstBlock.length)
      assert.deepEqual(city.models.map(model => model.id), firstBlock.map(store => String(store.id)))
      for (const vacant of city.empty) {
        assert.equal(vacant.wall, '989fa8')
        assert.equal(vacant.hasSign, false)
        await pointAt(vacant)
      }
      assert.equal(await selected.count(), 0)
      if (count === 7) {
        const panel = page.getByRole('complementary', { name: '선택한 점포 정보' })
        await page.getByRole('button', { name: '다음 판' }).click()
        await page.waitForFunction(() => window.__storeCity.empty.length === 5)
        assert.equal(await selected.count(), 0)
        assert.equal(await panel.count(), 0)
        await page.keyboard.press('Enter')
        await page.keyboard.press('Space')
        assert.equal(new URL(page.url()).pathname, '/stores')
        assert.equal(await panel.count(), 0)
        await page.getByRole('button', { name: '이전 판' }).click()
        await page.waitForFunction(() => window.__storeCity.empty.length === 0)
        await page.locator('.scene-content').evaluate(node => Promise.all(node.getAnimations().map(animation => animation.finished)))
      }
      for (const [index, model] of city.models.entries()) {
        await pointAt(model)
        await page.getByRole('button', { name: stores[index].name + ' 선택', pressed: true, exact: true }).waitFor()
        await overview.click()
        await page.getByRole('complementary', { name: '선택한 점포 정보' }).waitFor({ state: 'hidden' })
        await waitForOverview()
      }
      await scene.focus()
      const lastStore = page.getByRole('button', { name: stores.at(-1).name + ' 선택', pressed: true, exact: true })
      if (count === 7) {
        const next = page.getByRole('button', { name: '다음 판' })
        const previous = page.getByRole('button', { name: '이전 판' })
        const sixth = page.getByRole('button', { name: stores[5].name + ' 선택', exact: true })
        const seventh = page.getByRole('button', { name: stores[6].name + ' 선택', exact: true })
        const panel = page.getByRole('complementary', { name: '선택한 점포 정보' })
        async function checkBlock(index) {
          assert.equal(await page.locator('.scene-block-controls [role="status"]').textContent(), `${index + 1} / 2 판`)
          await page.waitForFunction(({ firstId, modelCount }) => window.__storeCity.blocks === 1
            && window.__storeCity.models.length === modelCount && window.__storeCity.models[0].id === firstId,
          { firstId: String(stores[index * 6].id), modelCount: index === 0 ? 6 : 1 })
          await waitForOverview()
          assert.equal(await page.locator('.scene-store-name:visible').count(), index === 0 ? 6 : 1)
        }
        assert.equal(await sixth.getAttribute('aria-pressed'), 'true')
        await page.keyboard.press('ArrowRight')
        await lastStore.waitFor()
        await checkBlock(1)
        await page.keyboard.press('ArrowLeft')
        await checkBlock(0)
        assert.equal(await sixth.getAttribute('aria-pressed'), 'true')
        await panel.waitFor()
        await next.click()
        await checkBlock(1)
        assert.equal(await selected.count(), 0)
        assert.equal(await panel.count(), 0)
        assert.equal(await page.locator('.scene-store-name[data-selected]').count(), 0)
        const secondBlock = await page.evaluate(() => window.__storeCity)
        assert.equal(secondBlock.empty.length, 5)
        await page.locator('.scene-content').evaluate(node => Promise.all(node.getAnimations().map(animation => animation.finished)))
        await pointAt(secondBlock.models[0])
        await lastStore.waitFor()
        await panel.waitFor()
        await overview.click()
        await previous.click()
        await checkBlock(0)
        await seventh.click()
        await checkBlock(1)
      }
      await scene.focus()
      await page.keyboard.press('End')
      await lastStore.waitFor()
      if (count === 3) {
        const setSceneTheme = theme => page.evaluate(mode => {
          document.documentElement.dataset.theme = mode
          window.dispatchEvent(new Event('stockflow:theme'))
        }, theme)
        await setSceneTheme('dark')
        await page.waitForFunction(() => window.__storeCity?.litPools === 6)
        const night = await page.evaluate(() => window.__storeCity)
        assert.ok(night.models.every(model => model.lit))
        assert.ok(night.empty.every(model => !model.lit))
        assert.equal(night.plots.filter(plot => plot.occupied).length, 3)
        for (const plot of night.plots) {
          assert.ok(plot.windows > 0)
          assert.equal(plot.litWindows, plot.occupied ? plot.windows : 0)
          assert.equal(plot.litLamps, plot.occupied ? 2 : 0)
          assert.equal(plot.litPools, plot.occupied ? 2 : 0)
        }
        await lastStore.waitFor()
        await page.keyboard.press('Escape')
        await waitForOverview()
        assert.equal(await page.locator('.scene-store-name[data-selected]').textContent(), stores.at(-1).name)
        await shot('store-city-night')
        await setSceneTheme('light')
        await page.waitForFunction(() => window.__storeCity?.litPools === 0
          && window.__storeCity.litSceneryWindows === 0
          && window.__storeCity.models.every(model => !model.lit))
      }
    }
    const [first, second] = state.stores
    await page.goto(origin + '/stores')
    await scene.waitFor()
    await waitForOverview()
    const select = store => page.getByRole('button', { name: store.name + ' 선택', exact: true })
    const showStatus = store => panel.getByRole('heading', { name: store.name, exact: true }).waitFor()
    const models = () => page.evaluate(() => window.__storeCity.models)
    await select(first).click()
    await panel.getByText('첫 설정 2단계 남음', { exact: true }).waitFor()
    const next = page.getByRole('button', { name: '다음 판' })
    const previous = page.getByRole('button', { name: '이전 판' })
    const canvas = await scene.elementHandle()
    const checklistUrl = origin + `/api/stores/${first.id}/onboarding`
    const unavailable = { status: 503, url: checklistUrl }
    // 정보창의 상태 조회가 완료된 뒤 진입 요청만 지연시킨다.
    const release = Promise.withResolvers()
    let requests = 0
    const delayedChecklist = async route => {
      requests += 1
      await release.promise
      await route.fulfill({ status: unavailable.status, json: { code: 'UNAVAILABLE', message: '점포 조회 지연 검사' } })
    }
    await page.route(checklistUrl, delayedChecklist)
    try {
      await Promise.all([
        page.waitForRequest(checklistUrl),
        panel.getByRole('button', { name: '점포 열기', exact: true }).click(),
      ])
      await scene.focus()
      for (const key of ['ArrowRight', 'ArrowDown', 'd', 's', 'End', 'Home', 'Enter', 'Space']) {
        await page.keyboard.press(key)
        assert.equal(await select(first).getAttribute('aria-pressed'), 'true', key)
      }
      assert.ok(await next.isDisabled())
      assert.ok(await previous.isDisabled())
      assert.ok(await select(second).isDisabled())
      await scene.scrollIntoViewIfNeeded()
      const otherModel = (await models()).find(model => model.id === String(second.id))
      await pointAt(otherModel)
      await showStatus(first)
      assert.equal(await select(first).getAttribute('aria-pressed'), 'true')
      assert.equal(await page.locator('.scene-store-name[data-selected]').textContent(), first.name)
      assert.equal(await page.locator('.scene-block-controls [role="status"]').textContent(), '1 / 2 판')
      assert.match(await scene.getAttribute('aria-label'), /점포 ID 21/)
      assert.equal(new URL(page.url()).pathname, '/stores')
    } finally { release.resolve() }
    await page.getByRole('alert').filter({ hasText: '점포 조회 지연 검사' }).waitFor()
    await page.unroute(checklistUrl, delayedChecklist)
    assert.equal(requests, 1)
    assert.ok(await canvas.evaluate(node => node.isConnected))
    assert.ok(await next.isEnabled())
    assert.equal(await select(first).getAttribute('aria-pressed'), 'true')
    // 다른 점포가 선택된 상태에서 카드로 재시도해도 실제 열기 대상과 선택이 일치한다.
    await select(second).click()
    await showStatus(second)
    const retry = Promise.withResolvers()
    await page.route(checklistUrl, async route => {
      await retry.promise
      await route.fallback()
    }, { times: 1 })
    try {
      await Promise.all([
        page.waitForRequest(checklistUrl),
        page.getByRole('button', { name: first.name + ' 열기', exact: true }).click(),
      ])
      assert.equal(await select(first).getAttribute('aria-pressed'), 'true')
      assert.equal(await page.locator('.scene-store-name[data-selected]').textContent(), first.name)
    } finally { retry.resolve() }
    await page.waitForURL('**/stores/21/onboarding')
    return unavailable
  } finally {
    state.stores.splice(0, state.stores.length, ...original)
    if (touch) {
      await page.setViewportSize(viewport)
      await touch.send('Emulation.setTouchEmulationEnabled', { enabled: false })
      await touch.detach()
    }
  }
}

/** 점포·설정·점원·계정 흐름을 검증하고 의도적으로 거절한 API 응답만 반환한다. */
export async function checkManagement(context) {
  const { page, origin, shot, noOverflow, staff, width } = context
  const state = await managementFixture(context)
  const expectedErrors = []
  const button = name => page.getByRole('button', { name, exact: true })
  const field = name => page.locator('main [name="' + name + '"]')
  const visit = path => page.goto(origin + path)
  const capture = async name => {
    await page.evaluate(() => { window.scrollTo(0, 0); return document.fonts.ready })
    await noOverflow()
    await shot('manage-' + name)
  }
  const member = name => page.locator('.staff-members article').filter({ hasText: name })
  const current = member('박서준')
  const rowButton = name => current.getByRole('button', { name, exact: true })
  const dialog = page.locator('.detail-dialog[open]')
  let ownerMaterials
  try {
    await visit('/stores')
    await page.getByText(/3D 표시를 사용할 수 없습니다/).waitFor()
    // 첫 설정을 마치지 않은 점주는 점포 선택 기록이 없어도 첫 점포의 설정 안내로 이동한다.
    const ownerContext = state.account.ownerContext
    state.account.ownerContext = { ...ownerContext, onboardingComplete: false }
    await page.evaluate(() => localStorage.removeItem('stockflow.selected-store.12'))
    await visit('/signup')
    await page.getByText('3/5 완료').waitFor()
    assert.equal(page.url(), origin + '/stores/21/onboarding')
    assert.equal(await page.evaluate(() => localStorage.getItem('stockflow.selected-store.12')), '21')
    await visit('/stores')
    await page.getByText(/3D 표시를 사용할 수 없습니다/).waitFor()
    await page.keyboard.press('End')
    assert.equal(await page.locator('.store-choice[data-selected="true"]').count(), 0)
    await button('모닝베이크 성수점 열기').click()
    await page.waitForURL('**/stores/21/onboarding')
    await visit('/stores')
    await page.getByText(/3D 표시를 사용할 수 없습니다/).waitFor()
    await button('라이트 모드').click()
    await button('모닝베이크 성수점 선택').click()
    await button('다크 모드').click()
    assert.equal(await button('모닝베이크 성수점 선택').getAttribute('aria-pressed'), 'true')
    await capture('stores-fallback')
    await page.getByRole('link', { name: '점포 등록', exact: true }).click()
    await field('name').fill('모닝베이크 잠실점')
    await button('라이트 모드').click()
    await capture('store-create')
    await button('등록').click()
    await button('모닝베이크 잠실점 열기').waitFor()
    assert.equal(state.stores.at(-1).name, '모닝베이크 잠실점')
    if (process.env.UI_TEST_THREE_BUILD) {
      state.scene = true
      if ([390, 1440].includes(width)) {
        await checkLoadingStoreKeyboardFocus(page, origin, state, true)
        await checkLoadingStoreKeyboardFocus(page, origin, state, false)
      }
      if ([1440, 390, 320].includes(width)) expectedErrors.push(await checkStoreCity(page, origin, state, width, shot))
      await checkLoadingStoreKeyboard(page, origin, state, 'Enter')
      await checkLoadingStoreKeyboard(page, origin, state, 'Space')
      await visit('/stores')
      const scene = page.locator('.scene-canvas')
      await scene.waitFor()
      const ownerScene = await readStoreMaterials(page)
      for (const { id } of state.stores) {
        assert.deepEqual(ownerScene[id], { wall: getStoreAccent(id).slice(1), platform: '9b9b9b', platformShape: 'BoxGeometry' })
      }
      assert.notEqual(ownerScene[21].wall, ownerScene[22].wall)
      ownerMaterials = ownerScene[21]
      await page.reload()
      assert.deepEqual(await readStoreMaterials(page), ownerScene)
      const sceneBounds = await scene.boundingBox()
      const trayBounds = await page.getByRole('region', { name: '내 점포' }).boundingBox()
      assert.ok(sceneBounds && trayBounds && sceneBounds.y + sceneBounds.height <= trayBounds.y)
      assert.ok(Math.abs(sceneBounds.width - trayBounds.width) <= 2)
      const background = () => scene.evaluate(node => getComputedStyle(node.closest('.scene-frame')).backgroundImage)
      const day = await background()
      await button('다크 모드').click()
      assert.notEqual(await background(), day)
      await button('라이트 모드').click()
      assert.equal(await background(), day)
      await button('라이트 모드').evaluate(node => node.blur())
      await checkStoreKeyboard(page, scene, state.stores)
      await page.keyboard.press('Space')
      await page.waitForURL('**/stores/21/onboarding')
      await visit('/stores')
      await scene.waitFor()
      await page.keyboard.press('Home')
      await page.getByRole('button', { name: '모닝베이크 성수점 선택', pressed: true }).waitFor()
      await capture('stores-light')
      await page.keyboard.press('Enter')
    } else {
      await button('모닝베이크 성수점 열기').click()
    }
    await page.getByText('3/5 완료').waitFor()
    state.account.ownerContext = ownerContext
    await capture('onboarding-light')
    const step = page.locator('.setup-steps li').filter({ hasText: '알림 기준 설정' })
    await step.getByRole('link').click()
    await page.waitForURL('**/settings#stock-alerts')
    await field('dailySendAt').waitFor()
    assert.ok(await page.locator('#stock-alerts').evaluate(node => node.getBoundingClientRect().top >= 58 && node.getBoundingClientRect().top < innerHeight))
    await page.locator('main').getByRole('link', { name: '첫 설정 안내' }).click()
    await step.getByRole('button', { name: '설정 확인 완료' }).click()
    await page.getByText('4/5 완료').waitFor()
    await button('다크 모드').click()
    await capture('onboarding-dark')
    await page.locator('.setup-steps li').filter({ hasText: '발주 설정' }).getByRole('link').click()
    await page.waitForURL('**/settings#reorder-settings')
    await page.locator('#reorder-settings select').selectOption('89')
    await field('coverageDays').fill('10')
    await button('라이트 모드').click()
    await page.locator('.settings-nav a[href="#store-info"]').click()
    await field('name').fill('모닝베이크 성수본점')
    await field('emailEnabled').check()
    await field('dailySendAt').fill('15:30')
    await field('dailySendAt').blur()
    await page.locator('[aria-label="저장된 회전율 설정"]').waitFor()
    await capture('settings-light')
    await button('다크 모드').click()
    assert.equal(await field('coverageDays').inputValue(), '10')
    await capture('settings-dark')
    await button('점포 정보 저장').click()
    await page.getByText('점포 정보를 저장했습니다.').waitFor()
    assert.equal(state.stores[0].name, '모닝베이크 성수본점')
    assert.equal(state.settings['settings/stock-alerts'].emailEnabled, false)
    await button('알림 설정 저장').click()
    await page.getByText('재고 알림 설정을 저장했습니다.').waitFor()
    assert.equal(state.settings['settings/stock-alerts'].dailySendAt, '15:30')
    await button('추천 설정 저장').click()
    await page.locator('#reorder-settings').getByText('저장했습니다.', { exact: true }).waitFor()
    assert.equal(state.settings['items/89/reorder-settings'].coverageDays, 10)
    await button('기본 시즌 목록 불러오기').click()
    await noOverflow()
    await button('시즌 전체 저장').click()
    await page.locator('#season-settings').getByText('저장했습니다.', { exact: true }).waitFor()
    assert.equal(state.settings['settings/seasons'].seasons.length, 4)
    await page.locator('[aria-label="회전율 수식 편집"] select').selectOption('CUSTOM')
    await field('customFormula').fill('NET_SALES / AVERAGE_CLOSING_STOCK')
    await button('회전율 설정 저장').click()
    await page.getByText('회전율 설정을 저장했습니다.').waitFor()
    assert.equal(state.settings['items/100/turnover-settings'].templateCode, 'CUSTOM')
    await noOverflow()

    await visit('/staff')
    await current.waitFor()
    await button('라이트 모드').click()
    await capture('staff-light')
    await field('storeId').selectOption('21')
    await field('loginId').fill('morning03')
    await field('displayName').fill('윤하늘')
    await page.locator('#staff-filter').selectOption('21')
    await member('이지수').waitFor({ state: 'detached' })
    await current.getByLabel('실입고 정정').check()
    await button('다크 모드').click()
    assert.equal(await field('displayName').inputValue(), '윤하늘')
    assert.equal(await page.locator('#staff-filter').inputValue(), '21')
    await capture('staff-dark')
    await rowButton('권한 저장').click()
    await page.getByText('배정·권한 변경을 저장했습니다.').waitFor()
    assert.ok(state.staff[0].canCorrectReceipt && state.staff[0].canViewDashboard)
    await rowButton('배정 회수').click()
    await rowButton('회수 확인').click()
    await current.getByText('배정 회수됨').waitFor()
    assert.ok(await current.getByLabel('실입고 정정').isDisabled())
    await rowButton('원래 점포로 복원').click()
    await current.getByLabel('대시보드 조회').check()
    await rowButton('복원 확인').click()
    await current.getByText('활성 배정').waitFor()
    assert.ok(state.staff[0].canViewDashboard && !state.staff[0].canCorrectReceipt)
    await field('password').fill(crypto.randomUUID())
    await button('계정 만들기').click()
    await member('윤하늘').waitFor()
    assert.equal(await field('password').inputValue(), '')
    await button('계정 관리: 윤하늘').click()
    await dialog.getByText(/morning03/).waitFor()
    await shot('staff-dialog')
    assert.ok(await dialog.evaluate(node => node.scrollWidth <= node.clientWidth))
    const close = dialog.getByRole('button', { name: '닫기', exact: true })
    let release
    const waiting = new Promise(resolve => { release = resolve })
    const denied = { status: 403, url: origin + '/api/staff/' + state.staff[0].id + '/password' }
    await page.route(denied.url, async route => {
      await waiting
      await route.fulfill({ status: denied.status, json: { code: 'ACCESS_DENIED', message: '접근 권한이 없습니다.' } })
    }, { times: 1 })
    try {
      await dialog.locator('[name="newPassword"]').fill(crypto.randomUUID())
      await button('비밀번호 재설정').click()
      assert.ok(await close.isDisabled())
      assert.ok(await page.locator('#staff-filter').isDisabled())
      await page.keyboard.press('Escape')
      assert.equal(await dialog.count(), 1)
    } finally { release() }
    await dialog.getByRole('alert').filter({ hasText: '접근 권한이 없습니다.' }).waitFor()
    await close.click()
    assert.ok(await page.locator('#staff-filter').isEnabled())
    await button('계정 관리: 윤하늘').click()
    assert.equal(await dialog.locator('[name="newPassword"]').inputValue(), '')
    await dialog.locator('[name="newPassword"]').fill(crypto.randomUUID())
    await button('비밀번호 재설정').click()
    await dialog.getByText('비밀번호를 재설정했습니다.').waitFor()
    await button('계정 삭제').click()
    await button('취소').click()
    assert.equal(state.staff.length, 4)
    await button('계정 삭제').click()
    await button('삭제').click()
    await page.getByText('점원 계정을 삭제했습니다.').waitFor()
    assert.equal(state.staff.length, 3)
    assert.equal(await dialog.count(), 0)
    await button('라이트 모드').click()
    await visit('/account')
    await page.locator('.account-identity').waitFor()
    await capture('owner-account')
    state.account = { ...state.account, entitlementActive: false, ownerContext: { ...state.account.ownerContext, entitlementState: 'INACTIVE' } }
    await visit('/staff')
    await current.waitFor()
    assert.ok(await current.getByLabel('대시보드 조회').isDisabled())
    assert.equal(await page.locator('#staff-create').count(), 0)
    await visit('/stores/21/settings')
    await page.locator('#stock-alerts input[type="time"]').waitFor()
    assert.ok(await field('name').isDisabled())
    assert.ok(await field('dailySendAt').isDisabled())

    state.account = { ...state.account, ownerContext: { entitlementState: 'NOT_PURCHASED', activeStoreIds: [] } }
    await page.route(origin + '/api/{stores,staff}?*', route => route.fulfill({
      json: { code: 'SUCCESS', data: { items: [], totalElements: 0, page: 0, size: 100 } },
    }), { times: 2 })
    await visit('/staff')
    await page.getByText('점포를 먼저 등록한 뒤 점원 계정을 생성해 주세요.').waitFor()
    assert.equal(await page.locator('#staff-create a').getAttribute('href'), '/stores/new')
    assert.equal(await button('계정 만들기').count(), 0)

    state.account = staff
    await visit('/stores/21/work')
    const work = page.getByRole('navigation', { name: '점원 업무 메뉴' })
    await work.waitFor()
    const backdrop = page.locator('.staff-work-scene')
    const task = work.getByRole('link', { name: '품목·재고' })
    await page.getByRole('main').getByText(staff.staffContext.storeName, { exact: true }).waitFor()
    if (state.scene) {
      const canvas = backdrop.locator('canvas')
      await canvas.waitFor()
      assert.deepEqual(await readStoreMaterials(page), { 21: ownerMaterials })
      await page.reload()
      assert.deepEqual(await readStoreMaterials(page), { 21: ownerMaterials })
      assert.equal(await backdrop.getAttribute('aria-hidden'), 'true')
      assert.equal(await canvas.getAttribute('tabindex'), '-1')
      assert.equal(await canvas.evaluate(node => getComputedStyle(node).pointerEvents), 'none')
      await page.keyboard.press('Home')
      assert.equal(await canvas.evaluate(node => node === document.activeElement), false)
      const sceneBounds = await backdrop.boundingBox()
      const taskBounds = await work.getByRole('link').first().boundingBox()
      assert.ok(sceneBounds && taskBounds && taskBounds.y < sceneBounds.y + sceneBounds.height)
    } else await page.getByText(/3D 표시를 사용할 수 없습니다/).waitFor()
    assert.equal(await work.getByRole('link').count(), 6)
    assert.equal(await task.getAttribute('href'), '/stores/21/items')
    await capture('work-light')
    await button('다크 모드').click()
    await capture('work-dark')
    state.scene = false
    await page.reload()
    await page.getByText(/3D 표시를 사용할 수 없습니다/).waitFor()
    assert.equal(await backdrop.count(), 0)
    await task.click()
    await page.waitForURL('**/stores/21/items')
    await visit('/account')
    await page.locator('.account-identity').waitFor()
    await capture('staff-account')
    await page.locator('.account-links').getByText('비밀번호 변경').click()
    await field('currentPassword').waitFor()
    await capture('password')
    const writes = state.writes.length
    await field('currentPassword').fill(crypto.randomUUID())
    await field('newPassword').fill('x')
    await button('비밀번호 변경').click()
    await page.locator('[name="newPassword"][aria-invalid="true"]').waitFor()
    assert.equal(state.writes.length, writes)
    await button('라이트 모드').click()
    assert.equal(await field('newPassword').inputValue(), 'x')
    await noOverflow()
    await field('newPassword').fill(crypto.randomUUID())
    await button('비밀번호 변경').click()
    await page.waitForURL('**/login')
    await page.getByRole('heading', { name: '로그인', exact: true }).waitFor()
    assert.equal(state.writes.at(-1), 'PUT /api/staff/me/password')
    await button('점원').click()
    await field('loginId').fill('seongsu01')
    await button('다크 모드').click()
    assert.equal(await field('loginId').inputValue(), 'seongsu01')
    await capture('login-staff')
    await button('점주').click()
    await field('email').waitFor()
    await button('라이트 모드').click()
    await capture('login-owner')
    return [...expectedErrors, denied]
  } finally { await state.dispose() }
}
