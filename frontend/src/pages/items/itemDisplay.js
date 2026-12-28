import { localizedNumberFormat } from "../../i18n/format.js"
import { catalog, fixed } from '../../i18n/catalog.js'
export const kindLabels = catalog({ RETAIL: fixed("itemdisplay.retailItem"), INGREDIENT: fixed("itemdisplay.ingredient") })
export const unitLabels = catalog({ EA: fixed("comments.units"), G: 'g', ML: 'mL' })
export const stockLabels = catalog({ normal: fixed("itemdisplay.normal"), low: fixed("itemdisplay.low"), high: fixed("itemdisplay.excess") })
const number = localizedNumberFormat()

/** 서버가 보낸 64비트 정수를 표시할 때에도 반올림하지 않는다. */
export function formatAmount(value, unit) {
    if (value == null) return '—'
    return number.format(BigInt(value)) + (unitLabels[unit] ?? unit)
}

/** 알림과 동일하게 기준값 자체는 정상 범위에 포함하고 미설정 기준은 비교하지 않는다. */
export function stockState(item, stock) {
    if (stock?.quantity == null) return undefined
    const quantity = BigInt(stock.quantity)
    if (item.shortageThreshold != null && quantity < BigInt(item.shortageThreshold)) return 'low'
    if (item.overstockThreshold != null && quantity > BigInt(item.overstockThreshold)) return 'high'
    return 'normal'
}

/** 목록과 대시보드의 상태별 집계는 미조회·실패 품목을 별도로 센다. */
export function inventorySummary(items, stocks) {
    if (!items) return { rows: [] }
    const counts = { all: items.length, normal: 0, low: 0, high: 0, pending: 0, failed: 0 }
    const rows = items.map(item => {
        const stock = stocks?.get(String(item.id))
        const state = stockState(item, stock)
        counts[state ?? (stock === null ? 'failed' : 'pending')]++
        return { item, stock, state }
    })
    return { rows, counts }
}

const symbols = [
    [/빵|바게트|크루아상|크로와상|베이글|샌드|스콘|롤|토스트/, 'bread'],
    [/케이크|쿠키|휘낭시에|파운드|디저트|머핀/, 'cake'],
    [/커피|아메리카노|원두|브루|에스프레소|카푸치노/, 'coffee'],
    [/라떼|주스|에이드|아이스티|시럽|스무디/, 'drink'],
    [/말차|녹차|홍차|허브|잎/, 'leaf'],
    [/밀가루|쌀|곡물|통밀/, 'grain'],
    [/우유|크림|버터|유제품/, 'milk'],
    [/소금|설탕|후추/, 'salt'],
]

/** 소금빵과 소금처럼 이름이 겹치면 완제품을 우선한다. 품목 유형은 서버 값을 유지한다. */
export function itemIcon(name) {
    return symbols.find(([pattern]) => pattern.test(name))?.[1] ?? 'box'
}
