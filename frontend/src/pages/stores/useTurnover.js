import {useEffect, useMemo, useState, useSyncExternalStore} from 'react'
import {listItems} from '../../api/inventoryApi.js'
import {loadChoices} from '../../api/purchaseApi.js'
import {getTurnover} from '../../api/turnoverApi.js'
import {createTurnoverRequest, initialTurnoverRange} from './turnoverState.js'

export const isAccessError = error => ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(error?.code)

/** 권한 확인에 실패한 경우에만 공통 접근 안내로 전환한다. */
export function useAccessError(error, onApiError) {
    useEffect(() => {
        if (isAccessError(error)) onApiError?.(error)
    }, [error, onApiError])
}

/** 점포나 조회 조건 변경 시 이전 요청을 중단한다. */
export function useTurnoverRequest(fetchData, args, dependencies) {
    const request = useMemo(() => createTurnoverRequest(fetchData), dependencies)
    const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
    useEffect(() => {
        void request.load(...args);
        return request.cancel
    }, [request])
    return state
}

/** 목록의 각 행과 기간별 상세가 동일한 404 복구 절차를 따른다. */
export function useTurnoverMetric({storeId, item, range, onApiError, onItemsRefreshed, version}) {
    const itemId = String(item.id)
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
                return {missing: error, items: await loadChoices(query => listItems(storeId, query), { signal })}
            } catch (recoveryError) {
                return {missing: error, recoveryError}
            }
        }
    }, [], [storeId, itemId, range.fromDate, range.toDate, retry, version])
    const metrics = state.data?.metrics
    useAccessError(state.error, onApiError)
    useAccessError(state.data?.recoveryError, onApiError)
    useEffect(() => {
        if (state.data?.items) onItemsRefreshed(state.data.items, item.name, itemId, state.data.missing)
    }, [state.data, onItemsRefreshed, item.name, itemId])
    const recoveryError = state.data?.recoveryError
    return { valid, metrics, state, recoveryError, retry: () => setRetry(value => value + 1) }
}
