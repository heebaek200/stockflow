import { currentLanguage } from "../../i18n/index.js"
/** API에서 보존한 64비트 정수 원문을 좌표용 숫자로 바꾸지 않고 표시한다. */
export function formatMetric(value) {
  return (typeof value === 'string' ? BigInt(value) : value).toLocaleString(currentLanguage())
}
