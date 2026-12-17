import assert from 'node:assert/strict'
import test from 'node:test'
import React from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'
import { ApiError } from '../src/api/ApiError.js'

const vite = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
const { FormError } = await vite.ssrLoadModule('/src/components/forms/FormError.jsx')

test('preserves and displays a server trace ID for support requests', () => {
  const error = new ApiError(500, { message: '요청을 처리하지 못했습니다.', traceId: 'trace-123' })
  const html = renderToStaticMarkup(React.createElement(FormError, { error }))

  assert.equal(error.traceId, 'trace-123')
  assert.match(html, /문의 시 요청 추적 ID: trace-123/)
})

test('does not display a trace ID when the server did not provide one', () => {
  const error = new ApiError(500, { message: '요청을 처리하지 못했습니다.' })
  const html = renderToStaticMarkup(React.createElement(FormError, { error }))

  assert.equal(error.traceId, undefined)
  assert.doesNotMatch(html, /요청 추적 ID/)
})

test('displays the retry wait time returned by the server', () => {
  const error = new ApiError(429, { message: '잠시 뒤 다시 시도해 주세요.' }, 17)
  const html = renderToStaticMarkup(React.createElement(FormError, { error }))

  assert.match(html, /잠시 뒤 다시 시도해 주세요\. \(17초\)/)
})

test.after(async () => { await vite.close() })
