import {useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore} from 'react'
import {listItems} from '../../api/inventoryApi.js'
import {loadChoices} from '../../api/purchaseApi.js'
import {getTurnover, getTurnoverSettings, saveTurnoverSettings} from '../../api/turnoverApi.js'
import {Button} from '../../components/ui/Button.jsx'
import {StatusMessage} from '../../components/ui/StatusMessage.jsx'
import {FormError} from '../../components/forms/FormError.jsx'
import {TextField} from '../../components/forms/TextField.jsx'
import {formatTurnoverMetric as metric} from '../../api/turnoverJson.js'
import {createTurnoverRequest, initialTurnoverRange, templates, unavailableMessages} from './turnoverState.js'

const selectClass = 'w-full min-w-0 rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5'
const isAccessError = error => ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(error?.code)

function useAccessError(error, onApiError) {
    useEffect(() => {
        if (isAccessError(error)) onApiError?.(error)
    }, [error, onApiError])
}

function useTurnoverRequest(fetchData, args, dependencies) {
    const request = useMemo(() => createTurnoverRequest(fetchData), dependencies)
    const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
    useEffect(() => {
        void request.load(...args);
        return request.cancel
    }, [request])
    return state
}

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

function TurnoverItems({storeId, account, settings = false, onApiError, itemCatalog: state}) {
    const [selection, setSelection] = useState('')
    const [refreshedItems, setRefreshedItems] = useState(null)
    const [itemNotice, setItemNotice] = useState('')
    const updateItems = useCallback((items, name) => {
        setRefreshedItems(items)
        setItemNotice(`${name} 품목의 회전율을 조회할 수 없습니다. 활성 품목 목록을 갱신했습니다.`)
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
        missing(error) { state.refreshMissing?.(itemId, { section: 'turnover', itemName: selected.name, action: '저장', message: error.message }) },
    }
    const items = refreshedItems ?? state.data ?? []
    const selected = items.find(item => String(item.id) === selection) ?? items[0]
    const itemId = selected ? String(selected.id) : ''
    useEffect(() => {
        // 첫 자동 선택도 확정해 목록의 순서만 바뀌었을 때 정상 품목을 유지한다.
        if (state.refreshMissing && itemId && selection !== itemId && !saving.current) setSelection(itemId)
    }, [state.refreshMissing, itemId, selection, pending])
    return <section className="panel min-w-0 space-y-4" aria-label={settings ? '회전율 설정' : '재고 회전율'}>
        <h2 className="text-lg font-bold">{settings ? '회전율 설정' : '재고 회전율'}</h2>
        {itemNotice && <StatusMessage>{itemNotice}</StatusMessage>}
        {state.missingNotices?.turnover && <StatusMessage error>{state.missingNotices.turnover.itemName} 품목의 회전율 설정 {state.missingNotices.turnover.action}에 실패했습니다. {state.missingNotices.turnover.message}</StatusMessage>}
        {state.pending && <StatusMessage>품목을 불러오는 중입니다.</StatusMessage>}
        {state.refreshing && <StatusMessage>품목 목록을 갱신하는 중입니다. 현재 편집 내용은 유지됩니다.</StatusMessage>}
        {state.error && <><FormError error={state.error}/>{!isAccessError(state.error) &&
            <Button secondary onClick={state.retry}>품목 다시 시도</Button>}</>}
        {!state.pending && !state.error && !items.length &&
            <StatusMessage>등록된 품목이 없습니다. 품목을 등록한 뒤 회전율을 확인해 주세요.</StatusMessage>}
        {selected && <>
            <label className="grid min-w-0 gap-1 text-sm font-semibold">회전율 품목
                <select className={selectClass} value={itemId} disabled={pending} onChange={event => {
                    if (!saving.current) {
                        setSelection(event.target.value);
                        setItemNotice('')
                    }
                }}>
                    {items.map(item => <option key={item.id}
                                               value={String(item.id)}>{item.name} · {item.baseUnit}</option>)}
                </select>
            </label>
            {settings ? <TurnoverEditor key={itemId} storeId={storeId} itemId={itemId} saveControl={saveControl}
                                       itemName={selected.name} onMissingItem={state.refreshMissing}/>
                : <TurnoverMetrics storeId={storeId} itemId={itemId} item={selected} onApiError={onApiError}
                                   onItemsRefreshed={updateItems}/>}
        </>}
    </section>
}

function TurnoverMetrics({storeId, itemId, item, onApiError, onItemsRefreshed}) {
    const [range, setRange] = useState(initialTurnoverRange)
    const [retry, setRetry] = useState(0)
    const valid = range.fromDate && range.toDate && range.fromDate <= range.toDate && range.toDate <= initialTurnoverRange().toDate
    // 품목 404와 점포 접근 확인은 같은 요청 세대에 속한다. 조건 변경 시 둘 다 폐기한다.
    const state = useTurnoverRequest(async signal => {
        if (!valid) return null
        try {
            return {metrics: await getTurnover(storeId, itemId, range, { signal })}
        } catch (error) {
            if (error.status !== 404 && error.code !== 'RESOURCE_NOT_FOUND') throw error
            try {
                return {missing: true, items: await loadChoices(query => listItems(storeId, query), { signal })}
            } catch (recoveryError) {
                return {missing: true, recoveryError}
            }
        }
    }, [], [storeId, itemId, range, retry])
    const metrics = state.data?.metrics
    useAccessError(state.error, onApiError)
    useAccessError(state.data?.recoveryError, onApiError)
    useEffect(() => {
        if (state.data?.items) onItemsRefreshed(state.data.items, item.name)
    }, [state.data, onItemsRefreshed, item.name])
    const recoveryError = state.data?.recoveryError
    return <>
        <div className="grid min-w-0 gap-3 sm:grid-cols-2">
            {['fromDate', 'toDate'].map((name, index) => <TextField key={name} label={index ? '회전율 종료일' : '회전율 시작일'}
                                                                    name={name} type="date" required
                                                                    max={initialTurnoverRange().toDate}
                                                                    value={range[name]}
                                                                    error={state.error?.fields?.[name]}
                                                                    onChange={event => setRange(current => ({
                                                                        ...current,
                                                                        [name]: event.target.value
                                                                    }))}/>)}
        </div>
        {!valid && <StatusMessage error>시작일과 종료일을 입력하고 시작일 ≤ 종료일 ≤ 오늘로 지정해 주세요.</StatusMessage>}
        {valid && state.pending && <StatusMessage>회전율을 불러오는 중입니다.</StatusMessage>}
        {state.error && <><FormError error={state.error}/>{!isAccessError(state.error) &&
            <Button secondary onClick={() => setRetry(value => value + 1)}>회전율 다시 시도</Button>}</>}
        {state.data?.missing && <div className="space-y-3">
            <StatusMessage error>{item.name} 품목의 회전율을 조회할 수
                없습니다.{recoveryError && ' 활성 품목 목록을 다시 확인하지 못했습니다.'}</StatusMessage>
            <FormError error={recoveryError}/>
            {!isAccessError(recoveryError) &&
                <Button secondary onClick={() => setRetry(value => value + 1)}>회전율 다시 시도</Button>}
        </div>}
        {valid && metrics && <div className="space-y-4" aria-label="회전율 조회 결과">
            <p className="text-sm">{item.name} · 기준 단위 {metrics.unit} · {range.fromDate} ~ {range.toDate}</p>
            <p className="text-2xl font-bold">회전율: {metrics.turnover === null ? '산출 불가' : metric(metrics.turnover)}</p>
            {metrics.turnover === null &&
                <StatusMessage>{unavailableMessages[metrics.unavailableReason] ?? '회전율을 계산할 수 없습니다.'}</StatusMessage>}
            <dl className="grid gap-3 text-sm sm:grid-cols-2">
                {[['순판매량', metrics.netSales], ['소비 출고량', metrics.consumptionIssues], ['일마감 평균 재고', metrics.averageClosingStock], ['기본 수식의 분자', metrics.numerator]].map(([label, value]) =>
                    <div key={label}>
                        <dt className="text-[#5d6f62]">{label}</dt>
                        <dd className="break-words font-semibold">{value === null ? (label === '기본 수식의 분자' ? '사용자 수식에서는 제공하지 않습니다.' : '데이터 없음') : `${metric(value)} ${metrics.unit}`}</dd>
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
            section: 'turnover', itemName, action: '조회', message: state.error.message,
        })
    }, [state.error, itemId, itemName, onMissingItem])
    if (state.pending) return <StatusMessage>저장된 회전율 설정을 불러오는 중입니다.</StatusMessage>
    if (state.error) return <><FormError error={state.error}/><Button secondary
                                                                      onClick={() => setRetry(value => value + 1)}>설정 다시
        시도</Button></>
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
        <div className="rounded-lg bg-[#edf1ec] p-3 text-sm" aria-label="저장된 회전율 설정">
            <h3 className="font-bold">저장된 설정</h3><p>{templates[saved.templateCode]}</p>
            {saved.templateCode === 'CUSTOM' && <p className="break-all">{saved.customFormula}</p>}
        </div>
        {!canEdit && <StatusMessage>회전율 설정 변경에는 유효한 이용권이 필요합니다. 저장된 설정은 조회할 수 있습니다.</StatusMessage>}
        <form onSubmit={submit} className="min-w-0 space-y-3" aria-label="회전율 수식 편집">
            <label className="grid gap-1 text-sm font-semibold">편집 중인 수식 템플릿
                <select className={selectClass} disabled={!canEdit || pending} value={draft.templateCode}
                        onChange={event => change('templateCode', event.target.value)}>
                    {Object.entries(templates).map(([code, label]) => <option key={code} value={code}>{label}</option>)}
                </select>
            </label>
            {draft.templateCode === 'CUSTOM' &&
                <TextField label="편집 중인 사용자 수식" name="customFormula" required maxLength={500}
                           value={draft.customFormula}
                           disabled={!canEdit || pending}
                           onChange={event => change('customFormula', event.target.value)}
                           error={error?.fields?.customFormula}/>}
            <p className="break-words text-sm text-[#5d6f62]">허용 변수: NET_SALES (순판매량), CONSUMPTION_ISSUES (소비 출고량),
                AVERAGE_CLOSING_STOCK (일마감 평균 재고). 십진수, +, -, *, /, 괄호와 공백을 사용할 수 있습니다. 수식 검증과 계산은 서버에서 수행합니다.</p>
            {error?.fields?.templateCode && <StatusMessage error>{error.fields.templateCode}</StatusMessage>}
            <FormError error={error}/>
            {success && <StatusMessage>회전율 설정을 저장했습니다.</StatusMessage>}
            <Button type="submit" disabled={!canEdit || pending}>{pending ? '저장 중입니다.' : '회전율 설정 저장'}</Button>
        </form>
    </div>
}
