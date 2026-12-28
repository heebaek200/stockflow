import { localizedDateTimeFormat } from "../../i18n/format.js"
import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { useId, useMemo, useState } from 'react'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { formatAmount } from './itemDisplay.js'

const tabs = ['ALL', 'RECEIPT', 'SALE', 'ISSUE']
const tabLabels = catalog({ ALL: fixed("ownerboardpage.all"), RECEIPT: fixed("movementhistory.receipt"), SALE: fixed("layoutnavigation.sales"), ISSUE: fixed("layoutnavigation.stockIssues") })
const types = catalog({
    INITIAL_STOCK: [fixed("stocktakespage.openingStock"), 'plus'],
    RECEIPT: [fixed("movementhistory.receipt"), 'incoming', 'RECEIPT'],
    SALE: [fixed("layoutnavigation.sales"), 'receipt', 'SALE'],
    CONSUMPTION_ISSUE: [fixed("stocktakespage.consumptionIssue"), 'outgoing', 'ISSUE'],
    OTHER_ISSUE: [fixed("stocktakespage.wasteOrLossIssue"), 'outgoing', 'ISSUE'],
    STOCKTAKE_ADJUSTMENT: [fixed("stocktakespage.stocktakeAdjustment"), 'list'],
    CORRECTION: [fixed("stocktakespage.correction"), 'edit'],
    CANCELLATION: [fixed("dialogs.cancel"), 'cycle'],
})
const recordedTime = localizedDateTimeFormat({
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Seoul',
})

/** 같은 시각에 저장된 변동은 64비트 ID 내림차순으로 정렬한다. */
function newestFirst(left, right) {
    const time = Date.parse(right.occurredAt) - Date.parse(left.occurredAt)
    if (time) return time
    return BigInt(left.id) > BigInt(right.id) ? -1 : BigInt(left.id) < BigInt(right.id) ? 1 : 0
}

/** 수량 부호가 아닌 거래 유형으로 분류해 실사·정정·취소는 전체에서만 표시한다. */
export function MovementHistory({ history, unit, pending, error, onRefresh, disabled }) {
    const id = useId()
    const [tab, setTab] = useState('ALL')
    const movements = useMemo(() => [...(history?.items ?? [])].sort(newestFirst), [history])
    const visible = tab === 'ALL' ? movements : movements.filter(row => types[row.type]?.[2] === tab)

    function navigate(event, index) {
        const next = {
            ArrowLeft: (index + tabs.length - 1) % tabs.length,
            ArrowRight: (index + 1) % tabs.length,
            Home: 0, End: tabs.length - 1,
        }[event.key]
        if (next == null) return
        event.preventDefault()
        setTab(tabs[next])
        event.currentTarget.parentElement.children[next].focus()
    }

    return <section className="mt-4">
        <div className="mb-2 flex flex-wrap items-center gap-2">
            <h3 className="font-bold" id={id}>{t("movementhistory.stockMovementHistory")}</h3>
            {history && <span role="status" className="text-xs text-muted">{visible.length}{t("headernotifications.items")}</span>}
            <button type="button" className="ml-auto inline-flex min-h-9 items-center gap-1 text-xs font-semibold text-accent"
                onClick={onRefresh} disabled={pending || disabled}>
                <Icon name="refresh" size={14} />{pending ? t("movementhistory.loading") : error ? t("boardcontrols.reload") : t("movementhistory.checkNewMovements")}
            </button>
        </div>
        <div role="tablist" aria-labelledby={id} className="movement-tabs">
            {tabs.map((label, index) => <button key={label} type="button" role="tab" id={id + label}
                aria-selected={tab === label} tabIndex={tab === label ? 0 : -1}
                aria-controls={id + '-panel'} onClick={() => setTab(label)}
                onKeyDown={event => navigate(event, index)}>{tabLabels[label]}</button>)}
        </div>
        <FormError error={error} />
        <div key={tab} id={id + '-panel'} role="tabpanel" aria-labelledby={id + tab}
            className="movement-panel" tabIndex={0} aria-busy={pending}>
            {!history && pending && <StatusMessage kind="loading">{t("movementhistory.loadingStockMovements")}</StatusMessage>}
            {history && !visible.length && <p role="status" className="py-10 text-center text-sm text-muted">
                {tab === 'ALL' ? t("movementhistory.stockMovements") : tabLabels[tab]}{" " + t("movementhistory.noHistory")}</p>}
            {visible.length > 0 && <table aria-label={t("movementhistory.stockMovementHistory")}>
                <thead className="sr-only"><tr><th>{t("movementhistory.movement")}</th><th>{t("movementhistory.time")}</th><th>{t("issuehistory.quantity")}</th></tr></thead>
                <tbody>{visible.map(row => {
                    const [label, icon] = types[row.type] ?? [row.type, 'list']
                    const delta = BigInt(row.quantityDelta)
                    return <tr key={row.id}>
                        <td><Icon name={icon} size={16} />{label}</td>
                        <td><time dateTime={row.occurredAt}>{recordedTime.format(new Date(row.occurredAt))}</time></td>
                        <td className={delta > 0n ? 'text-accent' : delta < 0n ? 'text-info' : 'text-ink'}>
                            {delta > 0n ? '+' : ''}{formatAmount(delta, unit)}
                        </td>
                    </tr>
                })}</tbody>
            </table>}
        </div>
    </section>
}
