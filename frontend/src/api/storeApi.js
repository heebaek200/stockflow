import {requestWithSession} from '../auth/session.js'
import {request} from './http.js'
import {parseInventoryJson} from './inventoryJson.js'

/** 로그인 세션으로 점포 목록의 한 페이지를 조회한다. */
export function listStores({page = 0, size = 100, signal} = {}) {
    const query = new URLSearchParams({page: String(page), size: String(size)})
    return requestWithSession((accessToken, requestSignal) => request(`/api/stores?${query}`, {
        accessToken, parseJson: parseInventoryJson, signal: requestSignal,
    }), {signal})
}

/** 등록 성공 판정에 쓰는 ID는 양의 64비트 정수 토큰만 허용하고 큰 값은 원문으로 보존한다. */
function parseStoreCreation(text) {
    return JSON.parse(text, (key, value, context) => {
        if (key !== 'id') return value
        // 큰 정수가 문자열로 변환된 뒤에는 서버가 처음부터 문자열을 보낸 경우와 구분할 수 없다.
        if (typeof value !== 'number') return undefined
        const token = context?.source ?? (Number.isSafeInteger(value) ? String(value) : '')
        if (!/^[1-9]\d{0,18}$/.test(token) || BigInt(token) > 9_223_372_036_854_775_807n) return undefined
        return Number.isSafeInteger(value) ? value : token
    })
}

/** 로그인 세션으로 점포를 등록한다. 응답 ID가 없으면 등록 결과가 미확정이다. */
export function createStore(body) {
    return requestWithSession(accessToken => request('/api/stores', {
        method: 'POST', body, accessToken, parseJson: parseStoreCreation,
    }))
}

/** 로그인 세션으로 소유 점포의 기본 정보를 조회한다. */
export function getStore(storeId, { signal } = {}) {
    return requestWithSession((accessToken, requestSignal) => request(`/api/stores/${encodeURIComponent(storeId)}`, {
        accessToken, parseJson: parseInventoryJson, signal: requestSignal}), {signal}
    )
}

/** 로그인 세션으로 점포명과 선택 상권 정보를 수정한다. */
export function updateStore(storeId, body) {
    return requestWithSession(accessToken => request(`/api/stores/${encodeURIComponent(storeId)}`, {
        method: 'PUT', body, accessToken, parseJson: parseInventoryJson,
    }))
}

/** 점포의 재고 알림 채널과 한국 기준 일일 발송 시각을 조회한다. */
export function getStockAlertSettings(storeId, {signal} = {}) {
    return requestWithSession((accessToken, requestSignal) => request(
        `/api/stores/${encodeURIComponent(storeId)}/settings/stock-alerts`,
        {accessToken, signal: requestSignal},
    ), {signal})
}

/** 두 채널의 사용 여부와 한국 시각(HH:mm)을 저장하고 서버 설정을 반환한다. */
export function updateStockAlertSettings(storeId, {headerEnabled, emailEnabled, dailySendAt}) {
    return requestWithSession(accessToken => request(
        `/api/stores/${encodeURIComponent(storeId)}/settings/stock-alerts`,
        {method: 'PUT', body: {headerEnabled, emailEnabled, dailySendAt}, accessToken},
    ))
}

/** 로그인 세션으로 점포의 서버 저장 첫 설정 체크리스트를 조회한다. */
export function getStoreOnboarding(storeId, {signal} = {}) {
    return requestWithSession((accessToken, requestSignal) => request(
        `/api/stores/${encodeURIComponent(storeId)}/onboarding`,
        {accessToken, parseJson: parseInventoryJson, signal: requestSignal}
    ), {signal})
}

/** 추천 또는 알림 설정을 확인한 단계를 서버에 완료 처리한다. */
export function confirmStoreOnboardingStep(storeId, stepCode) {
    return requestWithSession(accessToken => request(
        `/api/stores/${encodeURIComponent(storeId)}/onboarding/${encodeURIComponent(stepCode)}/confirmation`,
        {method: 'PUT', accessToken, parseJson: parseInventoryJson},
    ))
}

/** 확인한 소유 점포를 삭제한다. 성공 응답은 본문이 없다. */
export function deleteStore(storeId) {
    return requestWithSession(accessToken => request(`/api/stores/${encodeURIComponent(storeId)}`, {
        method: 'DELETE', accessToken,
    }))
}
