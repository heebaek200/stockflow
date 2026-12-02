import { failure } from './responses.js'
import { createMockRouter } from './routes.js'

async function readJson(request) {
  let body = ''
  for await (const chunk of request) body += chunk
  const value = body ? JSON.parse(body) : {}
  if (!value || typeof value !== 'object' || Array.isArray(value)) throw new Error('Expected a JSON object')
  return value
}

async function send(nodeResponse, response) {
  nodeResponse.writeHead(response.status, Object.fromEntries(response.headers))
  nodeResponse.end(await response.text())
}

/** HTTP/2 의사 헤더로 응답 처리가 깨지지 않도록 목 API에 필요한 인증 헤더만 전달한다. */
export function readAuthHeaders(requestHeaders) {
  const headers = new Headers()
  for (const name of ['authorization', 'cookie']) {
    if (typeof requestHeaders[name] === 'string') headers.set(name, requestHeaders[name])
  }
  return headers
}

/** Vite가 페이지로 연결하기 전에 로컬 목 API 경로를 먼저 처리한다. */
export function mockApiPlugin() {
  const handleRequest = createMockRouter()
  return {
    name: 'stockflow-mock-api',
    apply: 'serve',
    configureServer(server) {
      server.middlewares.use(async (request, response, next) => {
        const path = new URL(request.url, 'http://localhost').pathname
        if (!path.startsWith('/api/')) return next()

        let body
        try {
          body = await readJson(request)
        } catch {
          return send(response, failure('INVALID_REQUEST'))
        }
        try {
          const headers = readAuthHeaders(request.headers)
          await send(response, handleRequest(request.method, path, body, headers))
        } catch {
          if (!response.headersSent) await send(response, failure('INTERNAL_ERROR'))
          else response.end()
        }
      })
    },
  }
}
