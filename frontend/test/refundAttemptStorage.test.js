import assert from 'node:assert/strict'
import test from 'node:test'
import {
  clearRefundRequestKey,
  readRefundAttempt,
  readRefundRequestKey,
  refundAttemptStorageKey,
  saveRefundAttemptMode,
} from '../src/pages/billing/refundAttemptStorage.js'

function installBrowserStorage(context) {
  const values = new Map()
  const lockQueues = new Map()
  const lockNames = []
  const localStorage = {
    getItem(key) { return values.get(key) ?? null },
    setItem(key, value) { values.set(key, String(value)) },
    removeItem(key) { values.delete(key) },
  }
  const locks = {
    request(name, callback) {
      lockNames.push(name)
      const previous = lockQueues.get(name) ?? Promise.resolve()
      const current = previous.then(() => callback({ name }))
      lockQueues.set(name, current.catch(() => {}))
      return current
    },
  }

  const previousStorage = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  const previousNavigator = Object.getOwnPropertyDescriptor(globalThis, 'navigator')
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: localStorage })
  Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { locks } })

  context.after(() => {
    if (previousStorage) Object.defineProperty(globalThis, 'localStorage', previousStorage)
    else delete globalThis.localStorage
    if (previousNavigator) Object.defineProperty(globalThis, 'navigator', previousNavigator)
    else delete globalThis.navigator
  })

  return { values, lockNames }
}

test('동시에 시작한 두 탭은 계정·결제별 동일 환불 요청 키를 재사용한다', async context => {
  const { values, lockNames } = installBrowserStorage(context)

  const [tabAKey, tabBKey] = await Promise.all([
    readRefundRequestKey(12, 45),
    readRefundRequestKey(12, 45),
  ])

  assert.equal(tabAKey, tabBKey)
  assert.equal(readRefundAttempt(12, 45).requestKey, tabAKey)
  assert.equal(values.size, 1)
  assert.deepEqual(lockNames, [
    'stockflow.billing.refund.12.45',
    'stockflow.billing.refund.12.45',
  ])
})

test('늦게 도착한 이전 요청의 상태 저장과 키 삭제는 새 환불 요청 키를 바꾸지 않는다', async context => {
  const { values } = installBrowserStorage(context)

  const oldRequestKey = await readRefundRequestKey(12, 45)
  assert.equal(await clearRefundRequestKey(12, 45, oldRequestKey), true)

  const newRequestKey = await readRefundRequestKey(12, 45)
  assert.notEqual(newRequestKey, oldRequestKey)

  const [savedOldMode, clearedOldKey] = await Promise.all([
    saveRefundAttemptMode(12, 45, oldRequestKey, 'retry'),
    clearRefundRequestKey(12, 45, oldRequestKey),
  ])

  assert.equal(savedOldMode, false)
  assert.equal(clearedOldKey, false)
  assert.deepEqual(readRefundAttempt(12, 45), {
    requestKey: newRequestKey,
    mode: 'recheck',
  })
  assert.equal(values.get(refundAttemptStorageKey(12, 45)) !== undefined, true)
})
