import assert from 'node:assert/strict'
import test from 'node:test'
import { JSDOM } from 'jsdom'
import { consumeRecommendationTransfer, saveRecommendationTransfer } from '../src/pages/purchase/recommendationTransfer.js'

const dom = new JSDOM('', { url: 'https://localhost/stores/1/orders' })
Object.defineProperty(globalThis, 'sessionStorage', { configurable: true, value: dom.window.sessionStorage })
const recommendation = { accountId: '4', storeId: '1', itemId: '2', recommendedQuantity: '5600', unit: 'G' }

test('누락되거나 잘못된 토큰은 전달값을 소비하지 않고 일치하는 토큰만 한 번 사용한다', () => {
  const token = saveRecommendationTransfer(recommendation)
  assert.equal(consumeRecommendationTransfer(null), null)
  assert.equal(consumeRecommendationTransfer('wrong'), null)
  assert.deepEqual(consumeRecommendationTransfer(token), recommendation)
  assert.equal(sessionStorage.length, 0)
  assert.equal(consumeRecommendationTransfer(token), null)
})

test('이전 추천의 토큰으로 새 추천을 가져올 수 없다', () => {
  const previous = saveRecommendationTransfer(recommendation)
  const latest = { ...recommendation, itemId: '3', recommendedQuantity: '12', unit: 'EA' }
  const token = saveRecommendationTransfer(latest)
  assert.equal(consumeRecommendationTransfer(previous), null)
  assert.deepEqual(consumeRecommendationTransfer(token), latest)
})
