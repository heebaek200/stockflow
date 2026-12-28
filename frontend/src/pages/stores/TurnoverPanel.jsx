import { t } from '../../i18n/index.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'
import {EntryCard} from '../inventory/EntryLayout.jsx'
import {unitLabels} from '../items/itemDisplay.js'
import {useCallback, useEffect, useRef, useState} from 'react'
import {listItems} from '../../api/inventoryApi.js'
import {loadChoices} from '../../api/purchaseApi.js'
import {getTurnoverSettings, saveTurnoverSettings} from '../../api/turnoverApi.js'
import {Button} from '../../components/ui/Button.jsx'
import {StatusMessage} from '../../components/ui/StatusMessage.jsx'
import {FormError} from '../../components/forms/FormError.jsx'
import {TextField} from '../../components/forms/TextField.jsx'
import {formatTurnoverMetric as metric} from '../../api/turnoverJson.js'
import {initialTurnoverRange, templates, unavailableMessages} from './turnoverState.js'
import {isAccessError, useAccessError, useTurnoverMetric, useTurnoverRequest} from './useTurnover.js'

const selectClass = 'field'
/** 점포 변경은 선택 품목·응답·편집 상태를 함께 폐기한다. */
export function TurnoverPanel(props) {
    if (props.settings && props.account?.role !== 'OWNER') return null
    return props.itemCatalog ? <TurnoverItems key={props.storeId} {...props} />
        : <IndependentTurnoverItems key={props.storeId} {...props} />
}

function IndependentTurnoverItems(props) {
    const [retry, setRetry] = useState(0)
    const state = useTurnoverRequest(
        signal => loadChoices(query => listItems(props.storeId, query), { signal }),
        [],
        [props.storeId, retry],
    )
    return <TurnoverItems {...props} itemCatalog={{ ...state, retry: () => setRetry(value => value + 1) }} />
}

function TurnoverItems({storeId, account, settings = false, onApiError, itemCatalog: state, initialItemId, onItemsRefreshed}) {
    const [selection, setSelection] = useState(initialItemId ?? '')
    const [refreshedItems, setRefreshedItems] = useState(null)
    const [itemNotice, setItemNotice] = useState('')
    const updateItems = useCallback((items, name) => {
        setRefreshedItems(items)
        setItemNotice(t("turnoverpanel.unableToLoadTurnoverForTheActiveItemList", { v0: name }))
    }, [])
    const [pending, setPending] = useState(false)
    const [writeDenied, setWriteDenied] = useState(false)
    const saving = useRef(false)
    const canEdit = account?.ownerContext?.entitlementState === 'ACTIVE' && !writeDenied
    useAccessError(state.error, onApiError)
    const saveControl = {
        pending, canEdit,
        begin() {
            if (saving.current || !canEdit) return false
            saving.current = true;
            setPending(true);
            return true
        },
        finish() {
            saving.current = false;
            setPending(false)
        },
        deny() {
            setWriteDenied(true)
        },
        missing(error) { state.refreshMissing?.(itemId, { section: 'turnover', itemName: selected.name, action: t("entrylayout.save"), message: error.message }) },
    }
    const items = refreshedItems ?? state.data ?? []
    const selected = items.find(item => String(item.id) === selection) ?? items[0]
    const itemId = selected ? String(selected.id) : ''
    useEffect(() => {
        // 첫 자동 선택도 확정해 목록의 순서만 바뀌었을 때 정상 품목을 유지한다.
        if (state.refreshMissing && itemId && selection !== itemId && !saving.current) setSelection(itemId)
    }, [state.refreshMissing, itemId, selection, pending])
    const content = <>
        {itemNotice && <StatusMessage>{itemNotice}</StatusMessage>}
        {state.missingNotices?.turnover && <StatusMessage error>{state.missingNotices.turnover.itemName}{" " + t("turnoverpanel.itemTurnoverSettings") + " "}{state.missingNotices.turnover.action}{t("recommendationsettingspanel.failed") + " "}{state.missingNotices.turnover.message}</StatusMessage>}
        {state.pending && <StatusMessage kind="loading">{t("stockdeductionpage.loadingItems")}</StatusMessage>}
        {state.refreshing && <StatusMessage kind="loading">{t("recommendationsettingspanel.refreshingItemsCurrentEditsArePreserved")}</StatusMessage>}
        {state.error && <><FormError error={state.error}/>{!isAccessError(state.error) &&
            <Button secondary onClick={state.retry}>{t("turnoverpanel.retryItems")}</Button>}</>}
        {!state.pending && !state.error && !items.length &&
            <StatusMessage kind="empty">{t("turnoverpanel.noItemsRegisteredRegisterItemsBeforeCheckingTurnover")}</StatusMessage>}
        {selected && <>
            <label className="grid min-w-0 gap-1 text-sm font-semibold">{t("turnoverpanel.turnoverItem")}<select className={selectClass} value={itemId} disabled={pending} onChange={event => {
                    if (!saving.current) {
                        setSelection(event.target.value);
                        setItemNotice('')
                    }
                }}>
                    {items.map(item => <option key={item.id}
                                               value={String(item.id)}><TranslatedItemName item={item} option /> · {unitLabels[item.baseUnit] ?? item.baseUnit}</option>)}
                </select>
            </label>
            {settings ? <TurnoverEditor key={itemId} storeId={storeId} itemId={itemId} saveControl={saveControl}
                                       itemName={selected.name} onMissingItem={state.refreshMissing}/>
                : <TurnoverMetrics storeId={storeId} item={selected} onApiError={onApiError}
                                   onItemsRefreshed={onItemsRefreshed ?? updateItems}/>}
        </>}
    </>
    if (settings) return <EntryCard heading={t("turnoverpanel.turnoverSettings")} aria-label={t("turnoverpanel.turnoverSettings")} id="turnover-settings" icon="cycle">
        {content}
    </EntryCard>
    return <section className={initialItemId ? 'min-w-0 space-y-4' : 'panel min-w-0 space-y-4'} aria-label={t("turnoverpanel.stockTurnover")}>
        {!initialItemId && <h2 className="text-lg font-bold">{t("turnoverpanel.stockTurnover")}</h2>}
        {content}
    </section>
}

/** 조회 기간과 산출 불가 사유를 포함한 품목별 상세다. */
function TurnoverMetrics(props) {
    const {item} = props
    const [range, setRange] = useState(initialTurnoverRange)
    const {valid, state, metrics, retry, recoveryError} = useTurnoverMetric({...props, range})
    return <>
        <div className="grid min-w-0 gap-3 sm:grid-cols-2">
            {['fromDate', 'toDate'].map((name, index) => <TextField key={name} label={index ? t("turnoverpanel.turnoverEndDate") : t("turnoverpanel.turnoverStartDate")}
                                                                    name={name} type="date" required
                                                                    max={initialTurnoverRange().toDate}
                                                                    value={range[name]}
                                                                    error={state.error?.fields?.[name]}
                                                                    onChange={event => setRange(current => ({
                                                                        ...current,
                                                                        [name]: event.target.value
                                                                    }))}/>)}
        </div>
        {!valid && <StatusMessage error>{t("turnoverpanel.enterStartAndEndDatesWithStartEndToday")}</StatusMessage>}
        {valid && state.pending && <StatusMessage kind="loading">{t("turnoverpanel.loadingTurnover")}</StatusMessage>}
        {state.error && <><FormError error={state.error}/>{!isAccessError(state.error) &&
            <Button secondary onClick={retry}>{t("turnoverpanel.retryTurnover")}</Button>}</>}
        {state.data?.missing && <div className="space-y-3">
            <StatusMessage error><TranslatedItemName item={item} />{" " + t("turnoverpanel.unableToLoadThisItemSTurnover")}{recoveryError && " " + t("turnoverpanel.unableToRecheckActiveItems")}</StatusMessage>
            <FormError error={recoveryError}/>
            {!isAccessError(recoveryError) &&
                <Button secondary onClick={retry}>{t("turnoverpanel.retryTurnover")}</Button>}
        </div>}
        {valid && metrics && <div className="space-y-4" aria-label={t("turnoverpanel.turnoverQueryResult")}>
            <p className="text-sm"><TranslatedItemName item={item} />{" " + t("recommendationsettingspanel.baseUnit") + " "}{metrics.unit} · {range.fromDate} ~ {range.toDate}</p>
            <p className="text-2xl font-bold">{t("turnoverpanel.turnover") + " "}{metrics.turnover === null ? t("recommendationresult.unavailableCalculation") : metric(metrics.turnover)}</p>
            {metrics.turnover === null &&
                <StatusMessage>{unavailableMessages[metrics.unavailableReason] ?? t("turnoverpanel.unableToCalculateTurnover")}</StatusMessage>}
            <dl className="grid gap-3 text-sm sm:grid-cols-2">
                {[[t("dashboardmetrics.netSalesQuantity"), metrics.netSales], [t("turnoverpanel.consumptionIssueQuantity"), metrics.consumptionIssues], [t("turnoverpanel.averageClosingStock"), metrics.averageClosingStock], [t("turnoverpanel.defaultFormulaNumerator"), metrics.numerator]].map(([label, value]) =>
                    <div key={label}>
                        <dt className="text-muted">{label}</dt>
                        <dd className="break-words font-semibold">{value === null ? (label === t("turnoverpanel.defaultFormulaNumerator") ? t("turnoverpanel.unavailableForCustomFormulas") : t("turnoverpanel.noData")) : `${metric(value)} ${metrics.unit}`}</dd>
                    </div>)}
            </dl>
        </div>}
    </>
}

function TurnoverEditor({storeId, itemId, itemName, saveControl, onMissingItem}) {
    const [retry, setRetry] = useState(0)
    const state = useTurnoverRequest(signal => getTurnoverSettings(storeId, itemId, { signal }), [], [storeId, itemId, retry])
    useEffect(() => {
        if (state.error?.code === 'RESOURCE_NOT_FOUND') onMissingItem?.(itemId, {
            section: 'turnover', itemName, action: t("entryhistory.load"), message: state.error.message,
        })
    }, [state.error, itemId, itemName, onMissingItem])
    if (state.pending) return <StatusMessage kind="loading">{t("turnoverpanel.loadingSavedTurnoverSettings")}</StatusMessage>
    if (state.error) return <><FormError error={state.error}/><Button secondary
                                                                      onClick={() => setRetry(value => value + 1)}>{t("turnoverpanel.retrySettings")}</Button></>
    return <TurnoverForm key={retry} storeId={storeId} itemId={itemId} initial={state.data} saveControl={saveControl}/>
}

function TurnoverForm({storeId, itemId, initial, saveControl}) {
    const [saved, setSaved] = useState(initial)
    const [draft, setDraft] = useState(() => ({...initial, customFormula: initial.customFormula ?? ''}))
    const {pending, canEdit} = saveControl
    const [error, setError] = useState(null)
    const [success, setSuccess] = useState(false)
    const active = useRef(true)
    useEffect(() => {
        active.current = true;
        return () => {
            active.current = false
        }
    }, [])

    async function submit(event) {
        event.preventDefault()
        if (!saveControl.begin()) return
        setError(null);
        setSuccess(false)
        try {
            const result = await saveTurnoverSettings(storeId, itemId, {
                templateCode: draft.templateCode,
                customFormula: draft.templateCode === 'CUSTOM' ? draft.customFormula : null
            })
            if (active.current) {
                setSaved(result);
                setDraft({...result, customFormula: result.customFormula ?? ''});
                setSuccess(true)
            }
        } catch (failure) {
            if (active.current) {
                setError(failure)
                if (failure.code === 'ENTITLEMENT_REQUIRED') saveControl.deny()
                if (failure.code === 'RESOURCE_NOT_FOUND') saveControl.missing(failure)
            }
        } finally {
            saveControl.finish()
        }
    }

    function change(name, value) {
        setDraft(current => ({...current, [name]: value}));
        setSuccess(false)
    }

    return <div className="min-w-0 space-y-4">
        <div className="rounded-lg bg-canvas p-3 text-sm" aria-label={t("turnoverpanel.savedTurnoverSettings")}>
            <h3 className="font-bold">{t("turnoverpanel.savedSettings")}</h3><p>{templates[saved.templateCode]}</p>
            {saved.templateCode === 'CUSTOM' && <p className="break-all">{saved.customFormula}</p>}
        </div>
        {!canEdit && <StatusMessage>{t("turnoverpanel.changingTurnoverSettingsRequiresAValidSubscriptionSavedSettings")}</StatusMessage>}
        <form onSubmit={submit} className="entry-form" aria-label={t("turnoverpanel.editTurnoverFormula")}>
            <label className="grid gap-1 text-sm font-semibold">{t("turnoverpanel.formulaTemplateBeingEdited")}<select className={selectClass} disabled={!canEdit || pending} value={draft.templateCode}
                        onChange={event => change('templateCode', event.target.value)}>
                    {Object.entries(templates).map(([code, label]) => <option key={code} value={code}>{label}</option>)}
                </select>
            </label>
            {draft.templateCode === 'CUSTOM' &&
                <TextField label={t("turnoverpanel.customFormulaBeingEdited")} name="customFormula" required maxLength={500}
                           value={draft.customFormula}
                           disabled={!canEdit || pending}
                           onChange={event => change('customFormula', event.target.value)}
                           error={error?.fields?.customFormula}/>}
            <p className="break-words text-sm text-muted">{t("turnoverpanel.allowedVariablesNetSalesNetSalesConsumptionIssuesConsumption")}</p>
            {error?.fields?.templateCode && <StatusMessage error>{error.fields.templateCode}</StatusMessage>}
            <FormError error={error}/>
            {success && <StatusMessage kind="success">{t("turnoverpanel.turnoverSettingsSaved")}</StatusMessage>}
            <div className="management-actions"><Button type="submit" disabled={!canEdit || pending}>{pending ? t("turnoverpanel.savingInProgress") : t("turnoverpanel.saveTurnoverSettings")}</Button></div>
        </form>
    </div>
}
