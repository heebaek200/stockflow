import { createHash } from 'node:crypto'
import { createServer } from 'node:http'

export const POLICY_COMMENT = 'https://github.com/heebaek200/stockflow/issues/141#issuecomment-7935592851'
const allowedFields = Object.freeze({
  ownerPost: ['title', 'content'], ownerComment: ['content'],
  handoverPost: ['title', 'content'], handoverComment: ['content'], item: ['name'],
})
const languages = new Set(['ko', 'en', 'ja', 'zh-CN'])
const outcomes = new Set(['ALLOWED', 'INVALID_REQUEST', 'SOURCE_DENIED', 'FIELD_DENIED', 'CONTENT_DENIED', 'PROVIDER_FAILED'])

/** 파일 지문은 승인된 서버 자료와 현재 자료의 동일성 확인에만 사용한다. */
export const fingerprint = record => createHash('sha256').update(JSON.stringify(record)).digest('hex')
const reject = code => { throw Object.assign(new Error(code), { code }) }

/** Redis·JWT PoC의 허용 목록 감사 로그 방식: 요청값·본문·예외 원문은 받지 않는다. */
export function createAudit(write) {
  let sequence = 0
  return code => {
    if (!outcomes.has(code)) throw new Error('감사 로그 코드가 허용되지 않았습니다.')
    write(JSON.stringify({ event: 'TRANSLATION_BOUNDARY', sequence: ++sequence, outcome: code }) + '\n')
  }
}

export function containsRestrictedText(value) {
  return /(?:\b\d{2,3}[- .]?\d{3,4}[- .]?\d{4}\b|[\w.+-]+@[\w.-]+\.[a-z]{2,}|Bearer\s+\S+|AIza[\w-]+|-----BEGIN [\w ]*PRIVATE KEY-----|\beyJ[\w-]+\.[\w-]+\.[\w-]+)/iu.test(value)
}

/** 승인 목록은 서버 파일에서만 주입한다. 클라이언트의 원문·출처 주장·승인 플래그를 받지 않는다. */
export function createGate(dataset, manifest, audit) {
  const records = new Map(dataset.records.map(record => [record.id, structuredClone(record)]))
  const approvals = new Map(manifest.approvals.map(entry => [entry.id, structuredClone(entry)]))
  const validManifest = manifest.datasetId === dataset.datasetId
    && manifest.policyComment === POLICY_COMMENT && manifest.scope === 'LOCAL_MOCK_ONLY'
  return input => {
    try {
      if (!input || typeof input !== 'object' || Array.isArray(input)
        || Object.keys(input).sort().join(',') !== 'fields,language,resourceId'
        || typeof input.resourceId !== 'string' || !languages.has(input.language)
        || !Array.isArray(input.fields) || !input.fields.length || input.fields.length > 2
        || input.fields.some(field => typeof field !== 'string')
        || new Set(input.fields).size !== input.fields.length) reject('INVALID_REQUEST')
      const record = records.get(input.resourceId)
      if (!record) reject('SOURCE_DENIED')
      const fields = Object.hasOwn(allowedFields, record.type) ? allowedFields[record.type] : null
      if (!fields || input.fields.some(field => !fields.includes(field))) reject('FIELD_DENIED')
      const approval = approvals.get(record.id)
      if (!validManifest || record.origin !== 'SYNTHETIC' || !approval
        || approval.fingerprint !== fingerprint(record)
        || approval.fields.join(',') !== fields.join(',')) reject('SOURCE_DENIED')
      const items = input.fields.map(field => {
        const text = record.fields[field]
        if (typeof text !== 'string' || !text.trim() || text.length > 5000) reject('CONTENT_DENIED')
        if (containsRestrictedText(text)) reject('CONTENT_DENIED')
        return { field, text }
      })
      // 리소스 ID와 사용자 정보는 보내지 않고 검증 대상 필드만 전달한다.
      return { language: input.language, items }
    } catch (error) {
      const code = outcomes.has(error?.code) ? error.code : 'INVALID_REQUEST'
      audit(code)
      reject(code)
    }
  }
}

export async function listen(handler) {
  const server = createServer(handler)
  server.requestTimeout = 2000
  server.on('clientError', (_error, socket) => socket.end('HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n'))
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve))
  return { server, origin: `http://127.0.0.1:${server.address().port}`,
    close: async () => { server.closeAllConnections(); await new Promise(resolve => server.close(resolve)) } }
}

export function send(response, status, body) {
  response.writeHead(status, { 'content-type': 'application/json; charset=utf-8' })
  response.end(JSON.stringify(body))
}

export async function readJson(request) {
  let body = '', bytes = 0
  for await (const chunk of request) {
    bytes += chunk.length
    if (bytes <= 8192) body += chunk
  }
  if (bytes > 8192) reject('INVALID_REQUEST')
  try { return JSON.parse(body) } catch { reject('INVALID_REQUEST') }
}

/** 추천 AI 검증의 로컬 HTTP 대역과 호출 계수 방식을 재사용한다. 실제 공급자 설정은 읽지 않는다. */
export async function startMock() {
  const received = []
  let fault = null
  const mock = await listen(async (request, response) => {
    try {
      if (request.url !== '/translate' || request.method !== 'POST') return send(response, 404, { code: 'NOT_FOUND' })
      const body = await readJson(request)
      received.push({ body, headers: request.headers })
      if (fault) return send(response, 503, { error: fault })
      send(response, 200, { items: body.items.map(item => ({ field: item.field, text: 'MOCK_TRANSLATION_CANARY_141' })) })
    } catch { send(response, 400, { code: 'INVALID_REQUEST' }) }
  })
  return { ...mock, received, setFault: value => { fault = value } }
}

export function mockTransport(origin) {
  // URL·리디렉션·환경변수로 실제 공급자를 지정할 경로가 없다. Docker의 network:none도 함께 적용한다.
  if (!/^http:\/\/127\.0\.0\.1:[1-9]\d*$/.test(origin)) throw new Error('LOCAL_MOCK_ONLY')
  return async payload => {
    const response = await fetch(`${origin}/translate`, {
      method: 'POST', headers: { 'content-type': 'application/json' },
      body: JSON.stringify(payload), redirect: 'error', signal: AbortSignal.timeout(1000),
    })
    if (!response.ok) reject('PROVIDER_FAILED')
    return response.json()
  }
}

export async function startBoundary(gate, transport, audit) {
  return listen(async (request, response) => {
    try {
      // 쿼리·경로·헤더·요청 본문·공급자 응답을 로그나 오류 응답에 반사하지 않는다.
      if (request.method !== 'POST' || request.url !== '/translations') {
        audit('INVALID_REQUEST'); return send(response, 400, { code: 'INVALID_REQUEST' })
      }
      let input
      try { input = await readJson(request) } catch {
        audit('INVALID_REQUEST'); return send(response, 400, { code: 'INVALID_REQUEST' })
      }
      const payload = gate(input)
      let result
      try { result = await transport(payload) } catch {
        audit('PROVIDER_FAILED'); return send(response, 503, { code: 'PROVIDER_FAILED' })
      }
      audit('ALLOWED'); send(response, 200, result)
    } catch (error) {
      const code = outcomes.has(error?.code) ? error.code : 'INVALID_REQUEST'
      send(response, 400, { code })
    }
  })
}
