import { useEffect, useState } from 'react'
import { getRecommendation } from '../api/recommendationApi.js'
import { useTranslationContext } from './LanguageBoundary.jsx'

/** 언어 변경은 저장 이력 GET만 사용한다. 산정 POST와 입력 상태에는 관여하지 않는다. */
export function useRecommendationLanguage(result) {
  const context = useTranslationContext()
  const key = `${context?.accountKey}:${context?.storeId}:${context?.language}:${result.id}`
  const [state, setState] = useState(null)
  useEffect(() => {
    if (!context?.authenticated || !context.storeId || !result.id || result.explanationLanguage === context.language) return
    const controller = new AbortController()
    getRecommendation(context.storeId, result.id, controller.signal).then(data => {
      if (!controller.signal.aborted) setState({ key, data: data.result ?? data })
    }).catch(error => {
      if (!controller.signal.aborted) setState({ key, error })
    })
    return () => controller.abort()
  }, [key, result])
  if (state?.key === key) return state
  return { data: context && result.explanationLanguage !== context.language ? { ...result, localizedExplanation: null, explanationFallback: true } : result }
}
