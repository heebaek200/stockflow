import { localizedDateTimeFormat } from "../../i18n/format.js"
import { t } from '../../i18n/index.js'
import { useId, useRef } from 'react'
import { captureRequestScope } from '../../auth/requestScope.js'
import { Button } from '../../components/ui/Button.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { useDialog } from '../../components/ui/Dialogs.jsx'
import { formatAmount, unitLabels } from '../items/itemDisplay.js'

const today = localizedDateTimeFormat({ dateStyle: 'full', timeZone: 'Asia/Seoul' })

/** 이력이 없는 점원 업무는 제목과 입력 카드를 같은 너비로 중앙에 놓는다. */
export function EntryLayout({ title, history, children }) {
    return <section className={history ? 'inventory-entry' : 'inventory-entry solo'}>
        <header className="flex flex-wrap items-center justify-between gap-2">
            <h1 className="page-title">{title}</h1>
            <span className="text-xs text-muted sm:text-sm">{today.format(new Date())}</span>
        </header>
        <div className="entry-columns">
            <div className="grid min-w-0 gap-4">{children}</div>
            {history}
        </div>
    </section>
}

/** 업무 입력과 로딩·권한 안내를 한 카드에 모으고 관련 관리 화면을 연결한다. */
export function EntryCard({ title, icon, heading = title + " " + t("entrylayout.input"), tools, children, className = '', ...props }) {
    const id = useId()
    return <section {...props} className={`entry-card ${className}`} aria-labelledby={props['aria-label'] ? undefined : id}>
        <div className="entry-heading"><Icon name={icon} /><h2 id={id}>{heading}</h2>{tools}</div>
        <div className="entry-fields">{children}</div>
    </section>
}

/** 선택된 품목의 재고만 계산하고 실사는 실물 수량과의 차이를 부호와 함께 보여 준다. */
export function BalancePreview({ stock, quantity, label, error, onRefresh, disabled }) {
    const count = label === t("layoutnavigation.stocktakes")
    const entered = /^\d+$/.test(quantity) ? BigInt(quantity) : null
    const valid = stock && entered !== null && (count || entered > 0n) && entered <= 9223372036854775807n
    const unit = stock ? ' ' + (unitLabels[stock.unit] ?? stock.unit) : ''
    const result = valid ? (count ? entered - BigInt(stock.quantity) : BigInt(stock.quantity) - entered) : null
    const shortage = !count && result !== null && result < 0n
    return <div>
        <div className="entry-balance" aria-live="polite">
            <div><span>{t("adjustmentform.currentStock") + " "}</span><strong>{stock ? formatAmount(stock.quantity, unit) : error ? t("entrylayout.loadFailed") : t("entrylayout.loading")}</strong></div>
            <Icon name="arrow" />
            <div><span>{count ? t("entrylayout.adjustmentQuantity") : label + " " + t("entrylayout.after")}</span>
                <strong className={shortage ? 'text-danger' : ''}>
                    {shortage ? t("headernotifications.lowStock") : (count && result !== null && result > 0n ? '+' : '') + formatAmount(result, unit)}
                </strong>
            </div>
        </div>
        {(shortage || error) && <div className="mt-2 flex flex-wrap items-center gap-2 text-sm">
            {shortage && <span role="alert" className="text-danger">{t("entrylayout.theQuantityExceedsCurrentStock")}</span>}
            {onRefresh && <Button secondary disabled={disabled} onClick={onRefresh}>{t("entrylayout.reloadCurrentStock")}</Button>}
        </div>}
    </div>
}

/** 입력 초기화와 제출을 구분하고 요청 중에는 두 동작 모두 막는다. */
export function EntryActions({ title, onReset, pending, disabled }) {
    return <div className="entry-actions">
        <Button secondary onClick={onReset} disabled={pending}>{t("entrylayout.reset")}</Button>
        <Button type="submit" disabled={disabled || pending}><Icon name="check" size={16} />
            {pending ? t("ownerboardpage.saving") : title + " " + t("entrylayout.save")}</Button>
    </div>
}

/** 확인창 중복과 다른 점포·품목으로 넘어간 뒤의 저장을 방지한다. */
export function useConfirmEntry(scope) {
    const { confirm } = useDialog(scope)
    const waiting = useRef(false)
    return async (title, lines) => {
        const isCurrent = captureRequestScope()
        if (waiting.current || !isCurrent()) return false
        waiting.current = true
        try {
            const summary = <span className="entry-confirm">
                {lines.map(([label, value], index) => <span key={index}>
                    <span>{label}</span>{' '}<strong>{value}</strong>
                </span>)}
            </span>
            const accepted = await confirm(summary, { title: title + " " + t("entrylayout.confirmSave"), confirmLabel: t("entrylayout.save") })
            // 실입고는 요청 키를 보관하기 전에 점포가 바뀐 확인을 취소해야 한다.
            return accepted && isCurrent()
        } finally {
            waiting.current = false
        }
    }
}
