import { t } from '../../i18n/index.js'
import { useTranslation } from 'react-i18next'
import { localizeUi } from '../../i18n/catalog.js'
import { StatusMessage } from '../ui/StatusMessage.jsx'

/** 요청 전체의 오류를 표시하고 재요청 대기 시간이 있으면 함께 표시한다. */
export function FormError({ error }) {
  useTranslation()
  if (!error?.message) return null
  const text = error.status && !error.messageKey ? error.message : localizeUi(error.message)
  const message = error.retryAfter ? t("formerror.seconds", { v0: text, v1: error.retryAfter }) : text
  return <StatusMessage error>
    {message}
    {error.traceId && <span className="block">{t("formerror.requestTraceIdForSupport") + " "}{error.traceId}</span>}
  </StatusMessage>
}
