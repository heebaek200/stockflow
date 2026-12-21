import assert from 'node:assert/strict'
import test, { after } from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'

const dom = new JSDOM('<div id="root"></div>')
globalThis.window = dom.window
globalThis.document = dom.window.document
globalThis.IS_REACT_ACT_ENVIRONMENT = true

const { createRoot } = await import('react-dom/client')
const vite = await createServer({
    server: { middlewareMode: true, hmr: false, ws: false },
    appType: 'custom',
})
const { useRequestState } = await vite.ssrLoadModule('/src/hooks/useRequestState.js')

after(async () => {
    await vite.close()
    window.close()
})

test('연속 호출은 한 번만 실행하고, 실패 후에는 다시 시도할 수 있다', async () => {
    const root = createRoot(document.getElementById('root'))
    let requestState

    function Screen() {
        requestState = useRequestState()
        return null
    }

    await act(async () => {
        root.render(React.createElement(Screen))
    })

    let calls = 0
    let finishRequest

    const action = () => {
        calls++
        return new Promise(resolve => {
            finishRequest = resolve
        })
    }

    await act(async () => {
        void requestState.run(action)
        void requestState.run(action)
    })

    assert.equal(calls, 1)
    assert.equal(requestState.pending, true)

    await act(async () => {
        finishRequest('저장 완료')
    })

    assert.equal(requestState.pending, false)

    await act(async () => {
        await requestState.run(async () => {
            throw new Error('저장 오류 안내')
        })
    })

    assert.equal(requestState.pending, false)
    assert.equal(requestState.error.message, '저장 오류 안내')

    await act(async () => {
        await requestState.run(async () => '다시 저장 성공')
    })

    assert.equal(requestState.pending, false)
    assert.equal(requestState.error, undefined)

    await act(async () => root.unmount())
})