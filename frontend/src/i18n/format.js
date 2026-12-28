import { currentLanguage } from './index.js'

/** 표시 로캘만 전환하며 기존 시간대·정밀도 옵션과 입력 숫자는 그대로 사용한다. */
function displayFormatter(Factory, options) {
  let language, formatter
  function current() {
    const next = currentLanguage()
    if (language !== next) { language = next; formatter = new Factory(next, options) }
    return formatter
  }
  return { format: value => current().format(value), formatToParts: value => current().formatToParts(value) }
}
export const localizedDateTimeFormat = options => displayFormatter(Intl.DateTimeFormat, options)
export const localizedNumberFormat = options => displayFormatter(Intl.NumberFormat, options)
