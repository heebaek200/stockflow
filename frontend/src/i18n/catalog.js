import i18n, { t } from './index.js'

const marker = Symbol('fixedText')
/** 모듈 상수의 자료형·참조를 유지하면서 표시 문구만 현재 언어로 읽는다. */
export const fixed = key => ({ [marker]: key })
export function catalog(value) {
  if (!value || typeof value !== 'object') return value
  for (const key of Object.keys(value)) {
    const entry = value[key]
    if (entry?.[marker]) Object.defineProperty(value, key, { enumerable: true, configurable: true, get: () => t(entry[marker]) })
    else if (Array.isArray(entry) || Object.getPrototypeOf(entry ?? {}) === Object.prototype) catalog(entry)
  }
  return value
}
let lookup
/** 이미 표시한 고정 검증·상태 문구도 언어 전환 시 다시 선택한다. 사용자 원문에는 사용하지 않는다. */
export function localizeUi(value) {
  if (typeof value !== 'string') return value
  if (!lookup) {
    lookup = new Map()
    for (const language of ['ko', 'en', 'ja', 'zh-CN']) {
      for (const [key, text] of Object.entries(i18n.getResourceBundle(language, 'translation') ?? {})) {
        if (typeof text === 'string' && !text.includes('{{')) lookup.set(text, key)
      }
    }
  }
  return lookup.has(value) ? t(lookup.get(value)) : value
}
