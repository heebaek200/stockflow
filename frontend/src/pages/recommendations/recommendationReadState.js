export function historyFilters(search = '') {
  const params = new URLSearchParams(search)
  return { itemId: params.get('itemId') ?? '', fromDate: params.get('fromDate') ?? '', toDate: params.get('toDate') ?? '',
    page: /^\d{1,9}$/.test(params.get('page') ?? '') ? Number(params.get('page')) : 0 }
}

export function historyQuery(filters) {
  return new URLSearchParams(Object.entries(filters).filter(([, value]) => value !== '')).toString()
}

export function validateTrendRange({ fromMonth, toMonth }, currentMonth) {
  if (!fromMonth && !toMonth) return null
  const month = /^\d{4}-(0[1-9]|1[0-2])$/
  if (!month.test(fromMonth) || !month.test(toMonth)) return '시작 월과 종료 월을 함께 지정해 주세요.'
  const ordinal = value => Number(value.slice(0, 4)) * 12 + Number(value.slice(5))
  if (fromMonth > toMonth || toMonth > currentMonth || ordinal(toMonth) - ordinal(fromMonth) >= 24) return '미래 월을 제외하고 시작·종료 월 포함 최대 24개월을 선택해 주세요.'
  return null
}
