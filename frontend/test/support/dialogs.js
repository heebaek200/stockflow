import assert from 'node:assert/strict'
import React, { act } from 'react'

/** JSDOM에 없는 dialog API만 보완한다. 확인 여부는 실제 버튼과 키보드 이벤트로 결정한다. */
export async function dialogHarness(vite, window) {
  const prototype = window.HTMLDialogElement.prototype
  prototype.showModal ??= function () { this.open = true }
  prototype.close ??= function () { this.open = false }
  const { DialogProvider } = await vite.ssrLoadModule('/src/components/ui/Dialogs.jsx')
  return {
    wrap: child => React.createElement(DialogProvider, null, child),
    async accept(label = '확인') {
      const buttons = window.document.querySelectorAll('dialog[open] button')
      const button = [...buttons].find(item => item.textContent === label)
      assert.ok(button, '열린 대화상자에 확인 버튼이 있어야 합니다.')
      await act(async () => button.click())
    },
  }
}
