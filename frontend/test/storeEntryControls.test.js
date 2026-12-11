import assert from 'node:assert/strict'
import test from 'node:test'
import React from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'

const vite = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
const { StoreCard } = await vite.ssrLoadModule('/src/pages/stores/StoreCard.jsx')

const store = { id: 27, name: '광안리점' }

test('clicking a store card selects it without invoking the entry action', () => {
  const calls = []
  const card = StoreCard({
    store,
    href: '/stores/27/dashboard',
    onSelect: () => calls.push('focus'),
    onOpen: () => calls.push('open'),
  })
  const [selectionButton] = React.Children.toArray(card.props.children)

  selectionButton.props.onClick()

  assert.deepEqual(calls, ['focus'])
  assert.equal(selectionButton.type, 'button')
  assert.equal(selectionButton.props['aria-pressed'], false)
})

test('the separate open link invokes entry for the selected store', () => {
  const calls = []
  const card = StoreCard({
    store,
    href: '/stores/27/dashboard',
    onSelect: () => calls.push('focus'),
    onOpen: () => calls.push('open'),
  })
  const [, openLink] = React.Children.toArray(card.props.children)

  openLink.props.onClick()

  assert.deepEqual(calls, ['open'])
  assert.equal(openLink.type, 'a')
  assert.equal(openLink.props.href, '/stores/27/dashboard')
})

test('a focused store card exposes its selected state in rendered markup', () => {
  const html = renderToStaticMarkup(React.createElement(StoreCard, {
    store,
    href: '/stores/27/dashboard',
    selected: true,
    onSelect() {},
    onOpen() {},
  }))

  assert.match(html, /aria-pressed="true"/)
  assert.match(html, /aria-label="광안리점 선택"/)
  assert.match(html, /href="\/stores\/27\/dashboard" aria-label="광안리점 열기"/)
})

test.after(async () => { await vite.close() })
