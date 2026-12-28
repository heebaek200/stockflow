import { useEffect, useState, useSyncExternalStore } from 'react'
import { useTranslation } from 'react-i18next'
import { useTranslationContext } from './LanguageBoundary.jsx'
import { t } from './index.js'

/** 번역 상태와 관계없이 폼·검색·정렬에 쓰는 원문 객체는 변경하지 않는다. */
export function TranslatedText({ source, target, supplementary = false, plain = false }) {
  useTranslation()
  const context = useTranslationContext()
  const [original, setOriginal] = useState(false)
  const scope = context?.scope
  const enabled = context?.authenticated && context.language !== 'ko' && target?.resourceId && target?.sourceVersion
  const key = enabled ? scope.keyOf(target) : ''
  useSyncExternalStore(scope?.subscribe ?? (() => () => {}), scope?.getSnapshot ?? (() => 0), scope?.getSnapshot ?? (() => 0))
  useEffect(() => { if (enabled) scope.ensure(target); setOriginal(false) }, [scope, key, enabled])
  const state = enabled ? scope.get(key) : null
  if (state?.denied || scope?.isDenied()) return plain ? t('translation.accessChanged') : <span role="status">{t('translation.accessChanged')}</span>
  if (!enabled) return source
  const completed = state?.status === 'COMPLETED'
  const pending = !state || ['PENDING', 'PROCESSING'].includes(state.status)
  const reason = state?.reasonCode === 'QUOTA_LIMITED' ? 'quota' : state?.reasonCode === 'TRANSMISSION_NOT_APPROVED' ? 'notApproved' : 'unavailable'
  if (plain) return completed ? `${source} · ${state.translatedText}` : source
  if (supplementary) return <span className="translated-text"><span>{source}</span>
    <small className="translation-supplement">{completed ? state.translatedText : t(pending ? 'translation.pending' : `translation.${reason}`)}</small></span>
  return <span className="translated-text">
    <span>{supplementary || original || !completed ? source : state.translatedText}</span>
    {supplementary && completed && <small className="translation-supplement">{state.translatedText}</small>}
    <small className="translation-controls" onClick={event => event.stopPropagation()}>
      {completed ? <button type="button" onClick={event => { event.preventDefault(); setOriginal(value => !value) }}>{t(original ? 'translation.showTranslation' : 'translation.showOriginal')}</button>
        : <><span role="status">{t(pending ? 'translation.pending' : `translation.${reason}`)}</span>
          <button type="button" disabled={pending && !state?.translationId} onClick={event => { event.preventDefault(); pending ? scope.check(key) : scope.ensure(target, true) }}>{t(pending ? 'translation.check' : 'translation.retry')}</button></>}
    </small>
  </span>
}
export function TranslatedItemName({ item, option = false, displayName }) {
  const context = useTranslationContext()
  const [resolved, setResolved] = useState(null)
  const id = item.itemId ?? item.id
  useEffect(() => {
    if (!context?.authenticated || context.language === 'ko' || item.translationSourceVersion || !id || !context.storeId) return
    let current = true
    context.scope.itemSource(id).then(source => { if (current && source?.name === item.name) setResolved({ scope: context.scope, id, name: item.name, source }) })
    return () => { current = false }
  }, [context?.scope, id, item.name, item.translationSourceVersion])
  const source = resolved?.scope === context?.scope && resolved.id === id && resolved.name === item.name ? resolved.source : null
  return <TranslatedText source={displayName ?? item.name} supplementary plain={option} target={{ resourceType: 'ITEM', resourceId: id,
    sourceVersion: item.translationSourceVersion ?? source?.translationSourceVersion, storeId: context?.storeId, fields: ['name'] }} />
}
