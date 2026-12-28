import { requestWithSession } from '../auth/session.js'
import { request } from './http.js'
import { inventoryJsonInteger, parseInventoryJson } from './inventoryJson.js'

/** 원문은 보내지 않고 서버 식별자·버전·경로만 전달한다. */
export function requestTranslations(targetLanguage, targets, { signal } = {}) {
  return requestWithSession((accessToken, activeSignal) => request('/api/translations', {
    method: 'POST', accessToken, signal: activeSignal, parseJson: parseInventoryJson,
    body: { targetLanguage, targets: targets.map(target => ({
      resourceType: target.resourceType, fields: [...target.fields], resourceId: inventoryJsonInteger(target.resourceId), sourceVersion: inventoryJsonInteger(target.sourceVersion),
      ...(target.storeId ? { storeId: inventoryJsonInteger(target.storeId) } : {}),
      ...(target.postId ? { postId: inventoryJsonInteger(target.postId) } : {}),
    })) },
  }), { signal })
}
export function getTranslation(id, { signal } = {}) {
  return requestWithSession((accessToken, activeSignal) => request(`/api/translations/${encodeURIComponent(id)}`, {
    accessToken, signal: activeSignal, parseJson: parseInventoryJson,
  }), { signal })
}
