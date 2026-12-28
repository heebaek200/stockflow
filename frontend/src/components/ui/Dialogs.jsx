import { t } from '../../i18n/index.js'
import { useTranslation } from 'react-i18next'
import { localizeUi } from '../../i18n/catalog.js'
import { createContext, useContext, useId, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { Button } from './Button.jsx'

const DialogContext = createContext(null)

/** 여러 화면의 안내와 확인 요청을 순서대로 표시하고 각 요청을 한 번만 완료한다. */
export function DialogProvider({ children }) {
  const [current, setCurrent] = useState(null)
  const dialogs = useMemo(() => {
    const queue = []
    let sequence = 0
    function finish(request, accepted = false) {
      const index = queue.indexOf(request)
      if (index < 0) return
      queue.splice(index, 1)
      if (index === 0) setCurrent(queue[0] ?? null)
      request.resolve(request.confirm ? accepted : undefined)
    }
    return {
      open(owner, confirm, message, options) {
        return new Promise(resolve => {
          // 대기 중인 요청은 앞 대화상자의 버튼 대신 원래 호출 요소로 돌아간다.
          const opener = queue[0]?.opener ?? document.activeElement
          const request = { ...options, owner, confirm, message, opener, resolve, id: ++sequence }
          queue.push(request)
          if (queue.length === 1) setCurrent(request)
        })
      },
      dismiss(owner) {
        for (const request of queue.filter(item => item.owner === owner)) finish(request)
      },
      finish,
    }
  }, [])

  return <DialogContext.Provider value={dialogs}>
    {children}
    {current && <Dialog key={current.id} request={current} finish={dialogs.finish} />}
  </DialogContext.Provider>
}

/**
 * 대화상자를 연 화면이 사라지거나 대상이 바뀌면 대기 중인 확인까지 취소한다.
 * @param {unknown} scope 변경 시 기존 요청을 폐기할 품목·결제 등의 식별자
 * @returns {{alert: (message: string, options?: object) => Promise<void>, confirm: (message: import('react').ReactNode, options?: object) => Promise<boolean>}}
 */
export function useDialog(scope) {
  const dialogs = useContext(DialogContext)
  const owner = useId()
  useLayoutEffect(() => () => dialogs?.dismiss(owner), [dialogs, owner, scope])
  return {
    alert: (message, options) => dialogs.open(owner, false, message, options),
    confirm: (message, options) => dialogs.open(owner, true, message, options),
  }
}

/** 같은 삭제 버튼을 연달아 눌러도 확인 요청을 한 건만 대기시킨다. */
export function useDeleteConfirmation(scope) {
  const { confirm } = useDialog(scope)
  const waiting = useRef(false)
  return async (title, message) => {
    if (waiting.current) return false
    waiting.current = true
    try {
      return await confirm(message, { title, danger: true })
    } finally {
      waiting.current = false
    }
  }
}

/** 네이티브 모달의 배경 차단을 사용하고 위험한 동작은 취소에 초기 포커스를 둔다. */
function Dialog({ request, finish }) {
  useTranslation()
  const dialog = useRef(null)
  const cancel = useRef(null)
  const accept = useRef(null)
  const id = useId()
  const { title, message, danger, confirm, confirmLabel, opener } = request
  useLayoutEffect(() => {
    const element = dialog.current
    element.showModal()
    const initial = confirm && danger ? cancel.current : accept.current
    initial.focus()
    return () => {
      element.close()
      if (opener?.isConnected) opener.focus({ preventScroll: true })
    }
  }, [confirm, danger, opener])

  function handleKey(event) {
    if (event.key === 'Escape') {
      event.preventDefault()
      finish(request)
    } else if (event.key === 'Tab') {
      event.preventDefault()
      const buttons = [cancel.current, accept.current].filter(Boolean)
      const step = event.shiftKey ? -1 : 1
      const index = buttons.indexOf(document.activeElement)
      buttons[(index + step + buttons.length) % buttons.length].focus()
    }
  }

  return <dialog ref={dialog} className="app-dialog" aria-labelledby={id} aria-describedby={id + '-message'}
    onKeyDown={handleKey} onCancel={event => { event.preventDefault(); finish(request) }}
    onClose={event => { if (!event.currentTarget.open) finish(request) }}>
    <h2 id={id} className="text-xl font-bold">{localizeUi(title) ?? (confirm ? t("dialogs.confirm") : t("dialogs.notice"))}</h2>
    <p id={id + '-message'} className="mt-3 whitespace-pre-wrap text-muted">{localizeUi(message)}</p>
    <div className="mt-6 flex justify-end gap-3">
      {confirm && <Button ref={cancel} secondary onClick={() => finish(request)}>{t("dialogs.cancel")}</Button>}
      <Button ref={accept} danger={danger} onClick={() => finish(request, true)}>{localizeUi(confirmLabel) ?? t("dialogs.confirm")}</Button>
    </div>
  </dialog>
}
