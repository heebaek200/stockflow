import {useEffect, useState} from 'react'
import {getItemStock} from '../../api/inventoryApi.js'
import {Button} from '../../components/ui/Button.jsx'
import {FormError} from '../../components/forms/FormError.jsx'
import {StatusMessage} from '../../components/ui/StatusMessage.jsx'
import {formatAmount, unitLabels} from '../items/itemDisplay.js'

/** 선택한 품목의 현재고를 조회하고, 다른 품목으로 바뀌었을 때 이전 응답을 버린다. */
export function StockHint({storeId, itemId, onReadError, refreshToken}) {
    const [state, setState] = useState({})
    const [revision, setRevision] = useState(0)

    useEffect(() => {
        let active = true
        const controller = new AbortController()

        setState({})
        getItemStock(storeId, itemId, { signal: controller.signal }).then(stock => {
            if (active) setState({stock})
        }).catch(error => {
            if (!active) return
            setState({error})
            void onReadError?.(error)
        })

        return () => {
            active = false
            controller.abort()
        }
    }, [storeId, itemId, onReadError, refreshToken, revision])

    if (state.error) return <div className="grid justify-items-start gap-2">
        <FormError error={state.error}/>
        <Button secondary onClick={() => setRevision(current => current + 1)}>현재고 다시 조회</Button>
    </div>
    if (!state.stock) return <StatusMessage kind="loading">현재고를 불러오는 중입니다.</StatusMessage>

    return <p>현재고 <strong>{formatAmount(state.stock.quantity, ' ' + unitLabels[state.stock.unit])}</strong></p>
}
