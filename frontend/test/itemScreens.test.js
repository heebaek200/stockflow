import assert from 'node:assert/strict'
import test from 'node:test'
import React from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'

const vite = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
test.after(async () => { await vite.close() })
const { ItemEditorForm } = await vite.ssrLoadModule('/src/pages/items/ItemEditorForm.jsx')

test('등록 폼은 필수 품목 필드와 선택 단가를 제공한다', () => {
  const html = renderToStaticMarkup(React.createElement(ItemEditorForm, { onSave() {} }))
  assert.match(html, /<h2[^>]*>품목 등록<\/h2>/)
  assert.match(html, /<input(?=[^>]*\bname="name")(?=[^>]*\brequired="")[^>]*>/)
  for (const field of ['itemKind', 'baseUnit']) {
    assert.match(html, new RegExp(`<select(?=[^>]*name="${field}")(?=[^>]*required="")[^>]*>`))
  }
  const priceInput = html.match(/<input[^>]*name="defaultSaleUnitPrice"[^>]*>/)?.[0]
  assert.ok(priceInput)
  assert.match(priceInput, /inputMode="numeric"/i)
  assert.doesNotMatch(priceInput, /\brequired\b/)
  for (const field of ['shortageThreshold', 'overstockThreshold']) {
    const input = html.match(new RegExp(`<input[^>]*name="${field}"[^>]*>`))?.[0]
    assert.match(input, /inputMode="numeric"/i)
    assert.match(input, /value=""/)
    assert.doesNotMatch(input, /\brequired\b/)
  }
})

test('수정 폼은 상세 정보로 입력을 채우고 판매 단가 0을 빈칸으로 바꾸지 않는다', () => {
  const html = renderToStaticMarkup(React.createElement(ItemEditorForm, {
    item: { id: 7, name: '원두', itemKind: 'INGREDIENT', baseUnit: 'G', defaultSaleUnitPrice: 0 },
    onSave() {},
    onCancel() {},
  }))
  assert.match(html, /품목 수정/)
  assert.match(html, /name="name"[^>]*value="원두"/)
  assert.match(html, /<option value="INGREDIENT" selected="">/)
  assert.match(html, /<option value="G" selected="">/)
  assert.match(html, /name="defaultSaleUnitPrice"[^>]*value="0"/)
  assert.match(html, /<button[^>]*type="button"[^>]*>취소<\/button>/)
})
