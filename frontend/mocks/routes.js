import { createAuthMock } from './authMock.js'
import { failure } from './responses.js'

/** API 경로의 접두어에 따라 담당 목 처리기를 연결한다. */
export function createMockRouter() {
  const handlers = [
    { prefix: '/api/auth/', handle: createAuthMock() },
  ]

  return (method, path, body, headers) => {
    const handler = handlers.find(({ prefix }) => path.startsWith(prefix))
    return handler ? handler.handle(method, path, body, headers) : failure('RESOURCE_NOT_FOUND')
  }
}
