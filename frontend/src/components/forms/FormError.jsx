import { StatusMessage } from '../ui/StatusMessage.jsx'

/** 요청 전체의 오류를 표시하고 재요청 대기 시간이 있으면 함께 표시한다. */
export function FormError({ error }) {
  if (!error?.message) return null
  const message = error.retryAfter ? `${error.message} (${error.retryAfter}초)` : error.message
  return <StatusMessage error traceId={error.traceId}>{message}</StatusMessage>
}
