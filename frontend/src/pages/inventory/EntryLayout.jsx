import { useId, useRef } from 'react'
import { captureRequestScope } from '../../auth/requestScope.js'
import { Button } from '../../components/ui/Button.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { useDialog } from '../../components/ui/Dialogs.jsx'
import { formatAmount, unitLabels } from '../items/itemDisplay.js'

const today = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'full', timeZone: 'Asia/Seoul' })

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
export function EntryCard({ title, icon, heading = title + ' 입력', tools, children, className = '', ...props }) {
    const id = useId()
    return <section {...props} className={`entry-card ${className}`} aria-labelledby={props['aria-label'] ? undefined : id}>
        <div className="entry-heading"><Icon name={icon} /><h2 id={id}>{heading}</h2>{tools}</div>
        <div className="entry-fields">{children}</div>
    </section>
}

/** 선택된 품목의 재고만 계산하고 실사는 실물 수량과의 차이를 부호와 함께 보여 준다. */
export function BalancePreview({ stock, quantity, label, error, onRefresh, disabled, unconfirmed = false }) {
    const count = label === '실사'
    const entered = /^\d+$/.test(quantity) ? BigInt(quantity) : null
    const valid = !unconfirmed && stock && entered !== null && (count || entered > 0n) && entered <= 9223372036854775807n
    const unit = stock ? ' ' + (unitLabels[stock.unit] ?? stock.unit) : ''
    const result = valid ? (count ? entered - BigInt(stock.quantity) : BigInt(stock.quantity) - entered) : null
    const shortage = !count && result !== null && result < 0n
    return <div>
        <div className="entry-balance" aria-live="polite">
            <div><span>현재고 </span><strong>{stock ? formatAmount(stock.quantity, unit) : error ? '조회 실패' : '조회 중'}</strong></div>
            <Icon name="arrow" />
            <div><span>{count ? '조정 수량' : label + ' 후'}</span>
                <strong className={shortage ? 'text-danger' : ''}>
                    {unconfirmed ? '확인 필요' : shortage ? '재고 부족' : (count && result !== null && result > 0n ? '+' : '') + formatAmount(result, unit)}
                </strong>
            </div>
        </div>
        {(shortage || error) && <div className="mt-2 flex flex-wrap items-center gap-2 text-sm">
            {shortage && <span role="alert" className="text-danger">현재고보다 많은 수량입니다.</span>}
            {onRefresh && <Button secondary disabled={disabled} onClick={onRefresh}>현재고 다시 조회</Button>}
        </div>}
    </div>
}

/** 입력 초기화와 제출을 구분하고 요청 중에는 두 동작 모두 막는다. */
export function EntryActions({ title, onReset, pending, disabled }) {
    return <div className="entry-actions">
        <Button secondary onClick={onReset} disabled={pending}>초기화</Button>
        <Button type="submit" disabled={disabled || pending}><Icon name="check" size={16} />
            {pending ? '저장 중…' : title + ' 저장'}</Button>
    </div>
}

/** 확인창 중복과 다른 점포·품목으로 넘어간 뒤의 저장을 방지한다. */
export function useConfirmEntry(scope) {
    const { confirm } = useDialog(scope)
    const waiting = useRef(false)
    return async (title, lines, options = {}) => {
        const isCurrent = captureRequestScope()
        if (waiting.current || !isCurrent()) return false
        waiting.current = true
        try {
            const summary = <span className="entry-confirm">
                {options.warning && <span className="font-semibold text-danger">
                    {options.warning}
                </span>}
                {lines.map(([label, value], index) => <span key={index}>
                    <span>{label}</span>{' '}<strong>{value}</strong>
                </span>)}
            </span>
            const accepted = await confirm(summary, {
                title: title + ' 저장 확인',
                confirmLabel: options.confirmLabel ?? '저장',
                cancelLabel: options.cancelLabel,
            })
            // 실입고는 요청 키를 보관하기 전에 점포가 바뀐 확인을 취소해야 한다.
            return accepted && isCurrent()
        } finally {
            waiting.current = false
        }
    }
}
