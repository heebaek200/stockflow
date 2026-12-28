import { t } from '../../i18n/index.js'
import { useId, useLayoutEffect, useRef } from 'react'
import { Icon } from './Icon.jsx'
import { ThemeToggle } from './ThemeToggle.jsx'

/** 업무 상세를 모달로 열고, 닫을 때 목록의 원래 버튼이나 지정한 대체 요소로 돌아간다. */
export function DetailDialog({ title, icon, busy = false, onClose, focusSelector = 'h2', fallbackSelector, children }) {
    const dialog = useRef(null)
    const titleId = useId()
    useLayoutEffect(() => {
        const element = dialog.current
        const opener = document.activeElement
        element.showModal()
        return () => {
            element.close()
            // 새로 조회한 목록에서 기존 버튼이 사라졌을 수 있다.
            if (opener?.isConnected && opener !== document.body && !opener.disabled) opener.focus({ preventScroll: true })
            else if (fallbackSelector) document.querySelector(fallbackSelector)?.focus({ preventScroll: true })
        }
    }, [fallbackSelector])
    useLayoutEffect(() => {
        const element = dialog.current
        element.scrollTop = 0
        element.querySelector(focusSelector)?.focus({ preventScroll: true })
    }, [focusSelector])

    return <dialog ref={dialog} className="app-dialog detail-dialog" aria-labelledby={titleId}
        onCancel={event => { event.preventDefault(); if (!busy) onClose() }}>
        <div className="detail-dialog-head">
            <h2 tabIndex={-1} id={titleId} className="flex min-w-0 items-center gap-2 text-lg font-bold sm:text-xl">
                {icon}<span>{title}</span>
            </h2>
            <ThemeToggle />
            <button className="header-icon" type="button" aria-label={t("detaildialog.close")} disabled={busy} onClick={onClose}>
                <Icon name="close" size={20} />
            </button>
        </div>
        {children}
    </dialog>
}
