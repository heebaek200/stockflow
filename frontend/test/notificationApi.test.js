import assert from 'node:assert/strict'
import test from 'node:test'

const values = new Map()
globalThis.localStorage = {
    getItem: key => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, String(value)),
    removeItem: key => values.delete(key),
}
globalThis.window = { addEventListener() {} }
globalThis.BroadcastChannel = class { addEventListener() {} postMessage() {} }
Object.defineProperty(globalThis, 'navigator', {
    configurable: true,
    value: { locks: { request: (_name, callback) => callback() } },
})

const { signIn } = await import('../src/auth/session.js')
const { hasNextNotificationPage, listNotifications, markNotificationRead, markAllNotificationsRead } = await import('../src/api/notificationApi.js')

test('알림의 다음 페이지는 결과 건수와 API의 최대 페이지를 모두 적용한다', () => {
    assert.equal(hasNextNotificationPage(null), false)
    assert.equal(hasNextNotificationPage({ page: 0, size: 20, totalElements: 20 }), false)
    assert.equal(hasNextNotificationPage({ page: 0, size: 20, totalElements: 21 }), true)
    assert.equal(hasNextNotificationPage({ page: 21_474_835, size: 20, totalElements: 429_496_741 }), true)
    assert.equal(hasNextNotificationPage({ page: 21_474_836, size: 20, totalElements: 429_496_741 }), false)
})

test('알림 API는 인증을 적용하고 전체 미열람 건수와 큰 알림 ID를 보존한다', async context => {
    const accessToken = `test.${Buffer.from(JSON.stringify({ sid: crypto.randomUUID() })).toString('base64url')}.test`
    const notificationId = '9223372036854775807'
    const calls = []
    const signals = []
    context.mock.method(globalThis, 'fetch', async (url, options) => {
        if (url === '/api/auth/owners/login') return Response.json({ data: { accessToken, expiresIn: 900 } })
        if (url === '/api/auth/me') return Response.json({ data: { accountId: 1, role: 'OWNER' } })

        calls.push([url, options.method, options.headers.Authorization, options.body])
        signals.push(options.signal)
        const base = '/api/notifications'
        switch (url) {
            case `${base}?page=0&size=20`:
                return Response.json({ data: { items: [], page: 0, size: 20, totalElements: 0, unreadCount: 0 } })
            case `${base}?page=1&size=1`:
                return new Response(`{"data":{"items":[{"id":${notificationId},"type":"ENTITLEMENT_EXPIRY","storeId":null,"itemId":null,"notifiedAt":"2026-12-16T09:00:00+09:00","readAt":null}],"page":1,"size":1,"totalElements":5,"unreadCount":4}}`, {
                    headers: { 'Content-Type': 'application/json' },
                })
            case `${base}/${notificationId}/read`:
                return Response.json({ data: { unreadCount: 3 } })
            case `${base}/read-all`:
                return Response.json({ data: { unreadCount: 0 } })
            default:
                return Response.json({ status: 403, code: 'ACCESS_DENIED', message: '접근할 권한이 없습니다.', data: null, errors: [], traceId: 'test' }, { status: 403 })
        }
    })

    await signIn('owner', {})
    const controller = new AbortController()
    const empty = await listNotifications({ signal: controller.signal })
    assert.equal(signals[0], controller.signal)
    assert.deepEqual(empty.items, [])
    assert.equal(empty.unreadCount, 0)

    const page = await listNotifications({ page: 1, size: 1 })
    assert.equal(page.items[0].id, notificationId)
    assert.equal(page.unreadCount, 4)
    assert.deepEqual(await markNotificationRead(page.items[0].id), { unreadCount: 3 })
    assert.deepEqual(await markAllNotificationsRead(), { unreadCount: 0 })
    await assert.rejects(listNotifications({ page: 2 }), { status: 403, code: 'ACCESS_DENIED' })
    for (const id of [undefined, null, 0, -1, '9223372036854775808', 'read-all']) {
        await assert.rejects(markNotificationRead(id), { status: 400 })
    }

    const authorization = `Bearer ${accessToken}`
    assert.deepEqual(calls, [
        ['/api/notifications?page=0&size=20', 'GET', authorization, undefined],
        ['/api/notifications?page=1&size=1', 'GET', authorization, undefined],
        [`/api/notifications/${notificationId}/read`, 'PATCH', authorization, undefined],
        ['/api/notifications/read-all', 'PATCH', authorization, undefined],
        ['/api/notifications?page=2&size=20', 'GET', authorization, undefined],
    ])
})
