/** 전화번호로 식별되는 입력만 정리한다. 이메일·내선 메모 등 다른 연락처는 보존한다. */
export function formatSupplierContact(value) {
  if (!/^[0-9 -]+$/.test(value)) return value
  const digits = value.replace(/\D/g, '')
  const match = /^(02|01[016789]|0[3-6][1-5]|070|080)(\d{0,8})$/.exec(digits)
  if (!match) return value
  const [, area, number] = match
  if (!number) return area
  if (number.length <= 4) return `${area}-${number}`
  const middle = number.length <= 7 ? 3 : 4
  return `${area}-${number.slice(0, middle)}-${number.slice(middle)}`
}

/** 하이픈 바로 옆에서 삭제해도 커서가 멈추지 않도록 실제 숫자를 함께 지운다. */
export function editSupplierContact(previous, value, cursor, inputType = '') {
  if (inputType === 'insertFromPaste') {
    const trimmed = value.trim()
    if (/^[0-9 -]+$/.test(trimmed) && /^(02|01[016789]|0[3-6][1-5]|070|080)\d{7,8}$/.test(trimmed.replace(/\D/g, ''))) {
      cursor = Math.max(0, Math.min(trimmed.length, cursor - (value.length - value.trimStart().length)))
      value = trimmed
    }
  } else if (/\s$/.test(value)) return { value, cursor }
  if (inputType.startsWith('delete') && previous.replace(/\D/g, '') === value.replace(/\D/g, '')
    && previous.length === value.length + 1 && previous.includes('-')
    && formatSupplierContact(previous.replace(/-/g, '')) === previous) {
    if (inputType === 'deleteContentBackward' && cursor > 0) {
      value = value.slice(0, cursor - 1) + value.slice(cursor)
      cursor -= 1
    } else if (inputType === 'deleteContentForward') value = value.slice(0, cursor) + value.slice(cursor + 1)
  }
  const formatted = formatSupplierContact(value)
  if (formatted === value) return { value, cursor }
  const count = value.slice(0, cursor).replace(/\D/g, '').length
  let position = 0, seen = 0
  while (position < formatted.length && seen < count) {
    if (/\d/.test(formatted[position])) seen += 1
    position += 1
  }
  return { value: formatted, cursor: position }
}
