export const supported = ['ko', 'en', 'ja', 'zh-CN']
export const normalize = value => supported.includes(value) ? value : 'ko'
export function browserLanguage(values = []) {
  const value = values[0] ?? ''
  if (supported.includes(value)) return value
  if (/^en-/i.test(value)) return 'en'
  if (/^ja-/i.test(value)) return 'ja'
  if (/^ko-/i.test(value)) return 'ko'
  return 'ko'
}
export const resolveLanguage = ({ account, selected, browser = [] }) => account
  ? normalize(account.preferredLanguage)
  : selected ? normalize(selected) : browserLanguage(browser)

export function errorText(i18n, error) {
  const lang = normalize(i18n.language)
  const text = entry => {
    // 오류의 리소스 누락은 한국어 사전이 아닌 기존 서버 메시지로 돌아간다.
    const key = typeof entry.messageKey === 'string' ? entry.messageKey : ''
    if (!key.startsWith('validation.') || typeof i18n.getResource(lang, 'translation', key) !== 'string') return entry.message
    const args = Object.fromEntries(Object.entries(entry.messageArgs ?? {}).filter(([key, value]) =>
      ['min', 'max'].includes(key) && typeof value === 'number' && Number.isFinite(value)))
    const template = i18n.getResource(lang, 'translation', key)
    const required = [...template.matchAll(/{{\s*(\w+)\s*}}/g)].map(match => match[1])
    if (required.some(key => !Object.hasOwn(args, key))) return entry.message
    return i18n.t(key, { ...args, lng: lang, fallbackLng: false })
  }
  return { ...error, message: text(error), fields: error.fieldErrors
    ? Object.fromEntries(error.fieldErrors.map(field => [field.field, text(field)])) : { ...error.fields } }
}
