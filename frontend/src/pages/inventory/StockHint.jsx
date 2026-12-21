import {useEffect, useMemo, useState, useSyncExternalStore} from 'react'
import {getItemStock} from '../../api/inventoryApi.js'
import {createLatestRequest} from '../../async/createLatestRequest.js'
import {Button} from '../../components/ui/Button.jsx'
import {FormError} from '../../components/forms/FormError.jsx'
import {StatusMessage} from '../../components/ui/StatusMessage.jsx'
import {formatAmount, unitLabels} from '../items/itemDisplay.js'

/** 선택한 품목의 현재고를 조회하고, 다른 품목으로 바뀌었을 때 이전 응답을 버린다. */
export function StockHint({storeId, itemId, onReadError, refreshToken}) {
    const [revision, setRevision] = useState(0)
    const request = useMemo(() => createLatestRequest(
        signal => getItemStock(storeId, itemId, {signal}),
        {initialStatus: 'loading'},
    ), [storeId, itemId, onReadError, refreshToken, revision])
    const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)

    useEffect(() => {
        void request.load()
        return request.cancel
    }, [request])
    useEffect(() => {
        if (state.status === 'error') void onReadError?.(state.error)
    }, [state.status, state.error, onReadError])

    if (state.error) return <div className="grid justify-items-start gap-2">
        <FormError error={state.error}/>
        <Button secondary onClick={() => setRevision(current => current + 1)}>현재고 다시 조회</Button>
    </div>
    if (state.pending || !state.data) return <StatusMessage kind="loading">현재고를 불러오는 중입니다.</StatusMessage>

    return <p>현재고 <strong>{formatAmount(state.data.quantity, ' ' + unitLabels[state.data.unit])}</strong></p>
}
