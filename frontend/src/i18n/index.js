import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import ko from './locales/ko.json' with { type: 'json' }
import en from './locales/en.json' with { type: 'json' }
import ja from './locales/ja.json' with { type: 'json' }
import zh from './locales/zh-CN.json' with { type: 'json' }

export const languages = ['ko', 'en', 'ja', 'zh-CN']
export const languageStorageKey = 'stockflow.language'
/** 익명 언어는 명시적 선택 → 지원 브라우저 언어 → 한국어 순서다. */
export function anonymousLanguage(storage = null, browserLanguages = globalThis.window?.navigator ? globalThis.navigator?.languages ?? [] : []) {
  if (storage === null) { try { storage = globalThis.localStorage } catch { /* 브라우저 언어 선택은 계속한다. */ } }
  try { const explicit = storage?.getItem(languageStorageKey); if (languages.includes(explicit)) return explicit } catch { /* 저장소가 막혀도 브라우저 언어를 사용한다. */ }
  for (const language of browserLanguages) {
    if (/^zh-(CN|SG|Hans)(-|$)/i.test(language)) return 'zh-CN'
    const base = language.split('-')[0].toLowerCase()
    if (['ko', 'en', 'ja'].includes(base)) return base
  }
  return 'ko'
}
function initialLanguage() { try { return anonymousLanguage() } catch { return 'ko' } }
i18n.use(initReactI18next).init({
  resources: { ko: { translation: ko }, en: { translation: en }, ja: { translation: ja }, 'zh-CN': { translation: zh } },
  lng: initialLanguage(), supportedLngs: languages, fallbackLng: 'ko', initImmediate: false, keySeparator: false,
  interpolation: { escapeValue: false }, react: { useSuspense: false },
})
i18n.on('languageChanged', language => { if (globalThis.document) document.documentElement.lang = language })
if (globalThis.document) document.documentElement.lang = i18n.language
export const t = (key, options) => i18n.t(key, options)
export const currentLanguage = () => i18n.resolvedLanguage ?? 'ko'
export default i18n
