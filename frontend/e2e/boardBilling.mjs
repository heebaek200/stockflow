import assert from 'node:assert/strict'
import { checkCurrentMenu } from './navigation.mjs'

const ownerPath = '/owner-posts'
const handoverPath = '/stores/21/handover-posts'
const itemNames = ['소금빵', '하우스 원두', '유기농 우유', '강력분']
const createdAt = '2026-12-18T09:25:00+09:00'

/** 게시판 공개 범위와 수정 권한은 경로와 각 항목의 mine 필드로 구분한다. */
function boardFixture() {
  const posts = [
    ['QUESTION', '주말 빵 발주량은 어떻게 정하시나요?', '이도현'],
    ['INFO', '겨울철 우유 입고 시간 변경 안내', '김지윤'],
    ['FREE', '새로 들인 오븐으로 첫 소금빵을 구웠습니다', '윤서아'],
    ['QUESTION', '매장 마감 실사는 몇 시에 하시나요?', '최유진'],
    ['INFO', '밀가루 소분 보관과 재고 관리 팁', '박지호'],
  ].map(([category, title, authorName], i) => ({
    id: 31 - i, category, title, authorName, mine: i === 1, createdAt: new Date(Date.parse(createdAt) - i * 3540000).toISOString(),
    content: '다음 주부터 우유 입고 시간이 변경됩니다.\n아침 근무자는 입고 전 냉장고 수량을 확인해 주세요.',
  }))
  const handovers = [
    ['INVENTORY', '오전 실입고 수량 확인 부탁드립니다', '김지윤', 'OWNER'],
    ['FACILITY', '오븐 2호기 점검 일정', '박서준', 'STAFF'],
    ['CUSTOMER_SERVICE', '오후 예약 주문 포장 완료', '이지수', 'STAFF'],
  ].map(([category, title, authorName, authorRole], i) => ({
    id: i + 41, category, title, authorName, authorRole, mine: i === 1, createdAt, content: '다음 근무자가 확인해 주세요.',
  }))
  const comments = [
    { id: 1, mine: false, authorName: '최유진', createdAt, content: '시간 공유해 주셔서 감사합니다.' },
    { id: 2, mine: true, authorName: '김지윤', createdAt, content: '변경 사항이 생기면 다시 공유하겠습니다.' },
  ]
  return { posts, handovers, comments }
}

/** 테스트 전용 응답으로 서버 재확인과 환불 미확정 상태를 재현한다. 결제창은 호출하지 않는다. */
async function mockScreens({ page, origin, owner, staff }) {
  const { posts, handovers, comments } = boardFixture()
  const notifications = Array.from({ length: 21 }, (_, i) => ({
    id: i + 1, type: i === 2 ? 'ENTITLEMENT_EXPIRY' : i % 2 ? 'STOCK_EXCESS' : 'STOCK_SHORTAGE',
    storeId: i === 2 ? null : 21, itemId: i === 2 ? null : 1 + i % 4,
    notifiedAt: new Date(Date.parse(createdAt) - i * 1800000).toISOString(), readAt: i < 3 ? null : createdAt,
  }))
  const period = { acquiredAt: createdAt, startsAt: createdAt, expiresAt: '2027-01-17T09:25:00+09:00' }
  const payments = [
    { paymentId: 46, provider: 'TOSS_PAY', status: 'PENDING', refundable: false },
    { paymentId: 45, provider: 'KAKAOPAY', status: 'APPROVED', refundable: true, entitlement: period },
    { paymentId: 44, provider: 'TOSS_PAY', status: 'FAILED', failureCode: 'PAYMENT_CANCELLED', refundable: false },
    { paymentId: 43, provider: 'KAKAOPAY', status: 'APPROVED', refundStatus: 'SUCCEEDED', refundable: false },
  ].map(item => ({ ...item, amount: 9900 }))
  const state = { account: owner, refunds: [], prepared: [], approvals: [], reads: [], posts, comments }
  await page.route(origin + '/api/**', route => {
    const request = route.request()
    const { pathname, searchParams } = new URL(request.url())
    const path = pathname.slice('/api'.length)
    const method = request.method()
    const reply = data => route.fulfill({ json: { code: 'SUCCESS', data } })
    const done = () => route.fulfill({ status: 204 })
    const number = Number(searchParams.get('page'))
    const list = rows => ({ page: number, size: 20, totalElements: rows.length, items: rows.slice(number * 20, number * 20 + 20) })
    if (path === '/auth/me') return reply(state.account)
    if (path === '/stores/21') return reply({ id: 21, name: staff.staffContext.storeName })
    if (path.startsWith('/notifications')) {
      if (state.account.role !== 'OWNER') return route.fallback()
      if (method === 'PATCH') {
        state.reads.push(path)
        for (const item of notifications) {
          if (path === '/notifications/read-all' || path === '/notifications/' + item.id + '/read') item.readAt = createdAt
        }
      }
      const unreadCount = notifications.filter(item => !item.readAt).length
      return reply(method === 'PATCH' ? { unreadCount } : { ...list(notifications), unreadCount })
    }
    if (/^\/stores\/21\/items\/[1-4]$/.test(path)) {
      const id = Number(path.split('/').at(-1))
      return reply({ id, name: itemNames[id - 1] })
    }
    const base = [ownerPath, handoverPath].find(value => path === value || path.startsWith(value + '/'))
    if (base) {
      const [postId, section, commentId] = path.slice(base.length + 1).split('/')
      const rows = base === ownerPath ? posts : handovers
      const withDeletePermission = row => base === handoverPath && row
        ? { ...row, canDelete: state.account.role === 'OWNER' || row.mine === true }
        : row
      if (section === 'comments') {
        if (method === 'GET') return reply(list(base === ownerPath ? comments : []))
        const current = comments.find(item => item.id === Number(commentId))
        if (method === 'DELETE') { comments.splice(comments.indexOf(current), 1); return done() }
        const entry = current ?? { id: 3, mine: true, createdAt, authorName: owner.displayName }
        Object.assign(entry, request.postDataJSON())
        if (!current) comments.push(entry)
        return reply(entry)
      }
      if (!postId && method === 'GET') return reply(list(rows.filter(row =>
        (!searchParams.has('authorName') || row.authorName === searchParams.get('authorName')) &&
        row.title.includes(searchParams.get('title') ?? '')).map(withDeletePermission)))
      const current = rows.find(row => row.id === Number(postId))
      if (method === 'GET') return reply(withDeletePermission(current))
      if (method === 'DELETE') { rows.splice(rows.indexOf(current), 1); return done() }
      const entry = current ?? { id: 92, mine: true, authorName: state.account.displayName, createdAt }
      Object.assign(entry, request.postDataJSON())
      if (!current) rows.unshift(entry)
      return reply(withDeletePermission(entry))
    }
    if (path === '/entitlements/current') return reply(payments[1].refundable
      ? { state: 'ACTIVE', finalExpiresAt: period.expiresAt } : { state: 'INACTIVE', finalExpiresAt: null })
    if (path === '/payments') {
      if (method === 'GET') return reply(list(payments))
      state.prepared.push(request.postDataJSON().provider)
      return reply(payments[0])
    }
    const payment = payments.find(item => item.paymentId === Number(path.split('/')[2]))
    if (path.startsWith('/payments/') && payment) {
      if (method === 'GET') return reply(payment)
      if (path.endsWith('/approve')) {
        state.approvals.push(payment.paymentId)
        return reply(Object.assign(payment, { status: 'FAILED', failureCode: 'PAYMENT_DECLINED' }))
      }
      if (path.endsWith('/refunds')) {
        state.refunds.push(request.headers()['idempotency-key'])
        if (state.refunds.length === 1) return route.fulfill({ status: 409,
          json: { code: 'PAYMENT_RESULT_UNCONFIRMED', message: '환불 확인이 필요합니다.' } })
        Object.assign(payment, { refundStatus: 'SUCCEEDED', refundable: false })
        return reply({ paymentId: payment.paymentId, refundId: 7, status: 'SUCCEEDED' })
      }
    }
    return route.fallback()
  })
  return state
}

/** 제목·작성자 검색, 글과 댓글의 편집 및 목록 복귀, 점원 접근 제한을 검증한다. */
async function checkBoards({ page, origin, staff, button, capture }, state) {
  await page.goto(origin + ownerPath)
  const list = page.locator('.board-rows')
  const query = page.getByRole('searchbox', { name: '검색어' })
  await list.waitFor()
  await button('라이트 모드').click()
  await capture('board-owner-light')
  await page.getByLabel('검색 조건').selectOption('authorName')
  await query.fill('김지윤')
  await button('다크 모드').click()
  assert.equal(await query.inputValue(), '김지윤')
  await button('검색').click()
  await list.getByText('겨울철 우유 입고 시간 변경 안내').waitFor()
  assert.equal(await list.locator('li').count(), 1)
  const filteredUrl = page.url()
  await list.getByRole('link').click()
  const comment = page.locator('.board-comments')
  const textarea = comment.locator('textarea')
  await textarea.fill('좋은 정보 감사합니다.')
  await capture('board-detail-dark')
  await button('라이트 모드').click()
  assert.equal(await textarea.inputValue(), '좋은 정보 감사합니다.')
  assert.equal(await comment.getByRole('button', { name: '수정', exact: true }).count(), 1)
  await button('댓글 등록').click()
  const row = comment.locator('li').last()
  await row.getByText('좋은 정보 감사합니다.').waitFor()
  await row.getByRole('button', { name: '수정' }).click()
  await textarea.fill('내일 아침에 확인할게요.')
  await button('수정 저장').click()
  await row.getByText('내일 아침에 확인할게요.').waitFor()
  await row.getByRole('button', { name: '댓글 삭제' }).click()
  await button('확인').click()
  await comment.getByRole('heading', { name: '댓글 2개' }).waitFor()
  assert.equal(state.comments.length, 2)
  await page.locator('.board-back').click()
  await page.waitForURL(filteredUrl)
  await page.getByRole('link', { name: '글쓰기' }).click()
  await page.locator('[name="category"]').selectOption('INFO')
  const title = page.locator('[name="title"]')
  const content = page.locator('[name="content"]')
  await title.fill('원두 납품일 변경')
  await content.fill('금요일 오후 세 시에 입고됩니다.\n수량을 확인해 주세요.')
  await button('다크 모드').click()
  assert.equal(await title.inputValue(), '원두 납품일 변경')
  await capture('board-form-dark')
  await button('글 저장').click()
  await page.locator('article').getByRole('link', { name: '수정' }).click()
  await title.fill('원두 납품일 안내')
  await button('글 저장').click()
  await page.getByRole('heading', { name: '원두 납품일 안내' }).waitFor()
  await button('삭제').click()
  await page.getByRole('dialog').getByText(/댓글도 함께/).waitFor()
  await button('취소').click()
  assert.equal(state.posts.length, 6)
  await button('삭제').click()
  await button('확인').click()
  await page.waitForURL(filteredUrl)
  await list.waitFor()
  assert.equal(state.posts.length, 5)
  await page.getByLabel('검색 조건').selectOption('title')
  await query.fill('일치하는 글 없음')
  await button('검색').click()
  await page.getByText('검색 결과가 없습니다.').waitFor()
  await page.getByRole('link', { name: '전체 보기' }).click()
  await list.waitFor()
  state.posts.push(...Array.from({ length: 21 }, (_, i) => ({ ...state.posts[0], id: 100 + i, title: '주말 운영 ' + i })))
  await query.fill('주말')
  await button('검색').click()
  await button('다음').click()
  await list.getByText('주말 운영 20', { exact: true }).waitFor()
  const secondPage = page.url()
  assert.equal(new URL(secondPage).searchParams.get('page'), '1')
  await list.getByRole('link').last().click()
  await page.locator('.board-back').click()
  await page.waitForURL(secondPage)
  await list.getByText('주말 운영 20', { exact: true }).waitFor()
  await page.goto(origin + ownerPath + '/31/edit')
  await page.getByRole('heading', { name: '권한 없음' }).waitFor()
  assert.equal(await content.count(), 0)

  const handoverFilter = origin + handoverPath + '?page=0&size=20&title=' + encodeURIComponent('오후 예약')
  await page.goto(handoverFilter)
  await list.getByRole('link').click()
  await page.getByRole('heading', { name: '오후 예약 주문 포장 완료' }).waitFor()
  assert.equal(await page.locator('article').getByRole('link', { name: '수정' }).count(), 0)
  await button('삭제').click()
  await page.getByRole('dialog').getByText(/다른 작성자의 댓글도 함께/).waitFor()
  await button('확인').click()
  await page.waitForURL(url => url.pathname === handoverPath && url.searchParams.get('title') === '오후 예약')
  await page.getByText('검색 결과가 없습니다.').waitFor()

  state.account = staff
  await page.goto(origin + handoverPath)
  await list.waitFor()
  await checkCurrentMenu(page, handoverPath)
  await capture('board-handover-dark')
  assert.equal(await page.getByRole('button', { name: /^알림/ }).count(), 0)
  await list.getByRole('link').first().click()
  await page.getByText(/점포 구성원에게 공개됩니다/).waitFor()
  await checkCurrentMenu(page, handoverPath)
  assert.equal(await page.locator('article .board-actions').count(), 0)
  await page.goto(origin + ownerPath)
  await page.getByRole('heading', { name: '권한 없음' }).waitFor()
  await page.goto(origin + '/billing')
  await page.getByText('점주 계정에서 이용할 수 있습니다.').waitFor()
  assert.equal(await button('테스트 결제').count(), 0)
}

/** 알림 전환 중 모드·현재 페이지를 유지하고 읽음 처리와 결제 이동을 구분한다. */
async function checkNotifications({ page, origin, button, capture, inside }, state) {
  await page.goto(origin + handoverPath)
  const panel = page.getByRole('region', { name: '알림', exact: true })
  const bell = button('알림, 미열람 3건')
  await bell.click()
  await panel.getByText(/모닝베이크 연남점 · 소금빵/).first().waitFor()
  await inside(panel)
  await capture('alerts-dark')
  await panel.getByRole('button', { name: '다음' }).click()
  await panel.getByText('2 페이지').waitFor()
  await button('라이트 모드').click()
  await panel.getByText('2 페이지').waitFor()
  await panel.getByRole('button', { name: '이전' }).click()
  await panel.getByText('1 페이지').waitFor()
  await inside(panel)
  await capture('alerts-light')
  await button('재고 부족 읽음 처리').click()
  await button('알림, 미열람 2건').waitFor()
  await button('전체 읽음').click()
  await button('알림, 미열람 0건').waitFor()
  assert.deepEqual(state.reads, ['/notifications/1/read', '/notifications/read-all'])
  assert.ok(await button('전체 읽음').isDisabled())
  await button('알림 닫기').click()
  await panel.waitFor({ state: 'hidden' })
  assert.ok(await button('알림, 미열람 0건').evaluate(element => element === document.activeElement))
  await button('알림, 미열람 0건').click()
  await panel.getByRole('link', { name: '이용권 만료 예정' }).click()
  await page.waitForURL('**/billing')
}

/** 기존 결제 확인과 신규 환불 취소·재확인을 구분하고 모드 전환 뒤에도 같은 환불 키를 사용한다. */
async function checkBilling({ page, origin, button, capture, inside }, state) {
  const detail = page.getByRole('dialog', { name: '결제 상세', exact: true })
  const confirm = page.getByRole('dialog', { name: '전액 환불 확인' })
  const close = detail.getByRole('button', { name: '닫기' })
  const provider = page.getByRole('radio', { name: '토스페이' })
  await page.locator('#payment-open-45').waitFor()
  await capture('billing-light')
  await provider.check()
  await button('다크 모드').click()
  assert.ok(await provider.isChecked())
  await capture('billing-dark')
  await button('테스트 결제').click()
  await detail.getByText('#46', { exact: false }).waitFor()
  assert.deepEqual(state.prepared, ['TOSS_PAY'])
  await detail.getByRole('button', { name: '같은 결제 결과 다시 확인' }).click()
  await detail.getByText('결제 실패', { exact: true }).first().waitFor()
  assert.deepEqual(state.approvals, [46])
  await close.click()
  await page.locator('#payment-open-45').click()
  await detail.getByText('전액 환불 요청').waitFor()
  await inside(detail)
  await capture('billing-detail-dark')
  await detail.getByRole('button', { name: '라이트 모드' }).click()
  await detail.getByText('전액 환불 요청').click()
  await confirm.getByText(/#45 · 카카오페이 · 9,900원/).waitFor()
  await inside(confirm)
  await capture('refund-confirm-light')
  await page.keyboard.press('Escape')
  assert.equal(await confirm.count(), 0)
  assert.equal(state.refunds.length, 0)
  await detail.getByText('전액 환불 요청').click()
  await confirm.getByRole('button', { name: '확인', exact: true }).click()
  await detail.getByText(/환불 결과가 미확정/).waitFor()
  await close.click()
  await page.reload()
  await page.locator('#payment-open-45').click()
  await detail.getByText('같은 환불 결과 다시 확인').click()
  await detail.getByText('환불 완료', { exact: true }).waitFor()
  assert.ok(state.refunds[0])
  assert.deepEqual(state.refunds, [state.refunds[0], state.refunds[0]])
  assert.equal(await confirm.count(), 0)
  assert.equal(await button('전액 환불 요청').count(), 0)
  await capture('refund-result-light')
  await close.click()
  await page.locator('.billing-value').getByText('만료').waitFor()
  await page.goto(origin + '/billing/return/unknown')
  await page.getByRole('heading', { name: '결제 반환 오류' }).waitFor()
  assert.equal(state.prepared.length, 1)
}

/** 브라우저 세션마다 독립적인 모의 응답을 사용하고 의도한 미확정 응답만 허용한다. */
export async function checkBoardBilling(context) {
  const { page, origin, owner, shot, noOverflow } = context
  const state = await mockScreens(context)
  const actions = {
    ...context,
    button: name => page.getByRole('button', { name, exact: true }),
    capture: async name => {
      await page.evaluate(() => {
        if (!document.querySelector('dialog[open]')) window.scrollTo(0, 0)
        return document.fonts.ready
      })
      await noOverflow()
      await shot(name)
    },
  }
  await checkBoards(actions, state)
  state.account = owner
  await checkNotifications(actions, state)
  await checkBilling(actions, state)
  return [{ status: 409, url: origin + '/api/payments/45/refunds' }]
}
