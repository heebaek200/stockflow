import { createContext, useContext, useEffect, useLayoutEffect, useMemo, useState, useSyncExternalStore } from 'react'
import { useTranslation } from 'react-i18next'
import i18n, { anonymousLanguage, languageStorageKey, languages, t } from './index.js'
import { applyPreferredLanguage, getSessionSnapshot, subscribeSession } from '../auth/session.js'
import { getSelectedStoreId, subscribeStoreSelection } from '../pages/stores/storeSelectionState.js'
import { changePreferredLanguage } from '../api/accountApi.js'
import { getTranslation, requestTranslations } from '../api/translationApi.js'
import { createTranslationScope } from './translationScope.js'
import { FormError } from '../components/forms/FormError.jsx'
import { getItem } from '../api/inventoryApi.js'

export const TranslationContext = createContext(null)
/** 언어·계정·점포 전환은 번역 세대만 교체하고 업무 컴포넌트를 재마운트하지 않는다. */
export function LanguageBoundary({ children }) {
  const auth = useSyncExternalStore(subscribeSession, getSessionSnapshot, getSessionSnapshot)
  const { i18n: active } = useTranslation()
  const account = auth.status === 'authenticated' ? auth.account : null
  const accountKey = `${auth.generation}:${account?.role}:${account?.accountId}`
  const [, refreshStore] = useState(0)
  useEffect(() => subscribeStoreSelection(account?.accountId, () => refreshStore(value => value + 1)), [account?.accountId])
  const pathStore = globalThis.location?.pathname.match(/^\/stores\/([^/]+)/)?.[1]
  const storeId = account?.role === 'STAFF' ? account.staffContext?.storeId : getSelectedStoreId(account?.accountId) ?? pathStore
  useLayoutEffect(() => {
    const language = account ? (languages.includes(account.preferredLanguage) ? account.preferredLanguage : 'ko') : anonymousLanguage()
    void i18n.changeLanguage(language)
  }, [accountKey, account?.preferredLanguage])
  const language = account ? (languages.includes(account.preferredLanguage) ? account.preferredLanguage : 'ko') : active.resolvedLanguage ?? 'ko'
  const scope = useMemo(() => createTranslationScope({
    language, request: requestTranslations, read: getTranslation,
    lookupItem: (id, options) => getItem(storeId, id, options),
    interval: Number(import.meta.env?.VITE_TRANSLATION_POLL_INTERVAL_MS), maxPolls: Number(import.meta.env?.VITE_TRANSLATION_MAX_POLLS),
  }), [accountKey, storeId, language])
  useLayoutEffect(() => () => scope.dispose(), [scope])
  const value = useMemo(() => ({ scope, storeId, language, accountKey, authenticated: !!account }), [scope, storeId, language, accountKey, account])
  return <TranslationContext.Provider value={value}>{children}</TranslationContext.Provider>
}

/** 저장 실패나 계정 변경 뒤의 지연 응답은 현재 선택 언어로 채택하지 않는다. */
export function LanguageSelector({ account }) {
  const context = useContext(TranslationContext)
  const { i18n: active } = useTranslation()
  const [error, setError] = useState(), [pending, setPending] = useState(false)
  const auth = useSyncExternalStore(subscribeSession, getSessionSnapshot, getSessionSnapshot)
  useEffect(() => { setError(); setPending(false) }, [auth.generation, account?.accountId])
  async function choose(event) {
    const language = event.target.value
    if (!languages.includes(language)) return
    setError()
    if (!account) {
      try { localStorage.setItem(languageStorageKey, language) } catch { /* 명시 선택은 현재 탭에서도 적용한다. */ }
      await i18n.changeLanguage(language); return
    }
    const generation = auth.generation
    setPending(true)
    try {
      const saved = await changePreferredLanguage(language)
      if (languages.includes(saved.preferredLanguage) && applyPreferredLanguage(saved.preferredLanguage, generation)) await i18n.changeLanguage(saved.preferredLanguage)
    } catch (failure) { if (getSessionSnapshot().generation === generation) setError(failure) }
    finally { if (getSessionSnapshot().generation === generation) setPending(false) }
  }
  return <div className="language-selector">
    <label><span className="sr-only">{t('language.choose')}</span><select className="field" aria-label={t('language.choose')}
      value={active.resolvedLanguage ?? 'ko'} onChange={choose} disabled={pending}>
      <option value="ko">한국어</option><option value="en">English</option><option value="ja">日本語</option><option value="zh-CN">简体中文</option>
    </select></label>
    {context?.authenticated && context.language !== 'ko' && <button type="button" className="translation-check" onClick={() => context.scope.checkAll()}>{t('translation.check')}</button>}
    {error && <div role="alert" className="language-save-error"><span>{t('language.saveFailed')}</span><FormError error={error} /></div>}
  </div>
}
export const useTranslationContext = () => useContext(TranslationContext)
