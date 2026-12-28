import { readFileSync } from 'node:fs'
const wires = JSON.parse(readFileSync(new URL('./evidence/wire-fixtures.json', import.meta.url)))
const allowed = new Set(['ko', 'en', 'ja', 'zh-CN'])

/** 메모리 계정 대역만 제공한다. 인증·업무 API·DB·외부 공급자에는 연결하지 않는다. */
export function mockApi() {
  const accounts = new Map([
    ['owner-a', { ...wires.account, preferredLanguage: 'ja' }],
    ['staff-a', { ...wires.account, role: 'STAFF', preferredLanguage: 'en', ownerContext: null, staffContext: { storeId: 141 } }],
    ['legacy-owner', { ...wires.account, accountId: 142, preferredLanguage: 'ko' }],
  ])
  const sessions = new Map()
  let sequence = 0
  return { name: 'stage2-memory-api', configureServer(server) {
    server.middlewares.use(async (request, response, next) => {
      if (!request.url.startsWith('/mock/')) return next()
      const send = (status, data, error) => {
        response.statusCode = status; response.setHeader('Content-Type', 'application/json')
        response.end(JSON.stringify(error ?? { data }))
      }
      const cookie = /stage2_session=([^;]+)/.exec(request.headers.cookie ?? '')?.[1]
      const current = () => accounts.get(sessions.get(cookie)) ?? null
      try {
        let text = ''; for await (const chunk of request) { text += chunk; if (text.length > 2048) throw new Error('INVALID_REQUEST') }
        const body = text ? JSON.parse(text) : {}
        if (request.url === '/mock/me' && request.method === 'GET') return send(200, current())
        if (request.url === '/mock/login' && request.method === 'POST') {
          if (!accounts.has(body.key)) return send(400, null, { code: 'INVALID_REQUEST', message: '합성 계정을 확인해 주세요.' })
          const sid = `local-${++sequence}`; sessions.set(sid, body.key)
          response.setHeader('Set-Cookie', `stage2_session=${sid}; HttpOnly; SameSite=Strict; Path=/mock`)
          return send(200, accounts.get(body.key))
        }
        if (request.url === '/mock/logout' && request.method === 'POST') {
          sessions.delete(cookie); response.setHeader('Set-Cookie', 'stage2_session=; Max-Age=0; HttpOnly; SameSite=Strict; Path=/mock'); return send(200, null)
        }
        if (request.url === '/mock/preference' && request.method === 'PATCH') {
          if (!current()) return send(401, null, { code: 'UNAUTHENTICATED', message: '로그인이 필요합니다.' })
          if (!allowed.has(body.preferredLanguage) || Object.keys(body).join(',') !== 'preferredLanguage') return send(400, null, wires.legacy)
          const account = { ...current(), preferredLanguage: body.preferredLanguage }; accounts.set(sessions.get(cookie), account); return send(200, account)
        }
        const match = /^\/mock\/error\/(legacy|extended|missing)$/.exec(request.url)
        if (match) return send(400, null, wires[match[1]])
        send(404, null, { code: 'RESOURCE_NOT_FOUND', message: '검증 경로가 없습니다.' })
      } catch { send(400, null, { code: 'INVALID_REQUEST', message: '요청 형식을 확인해 주세요.' }) }
    })
  } }
}
