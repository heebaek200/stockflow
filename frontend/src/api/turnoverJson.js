/** 회전율 응답의 숫자 토큰을 문자열로 보존해 소수와 큰 정수의 정밀도를 유지한다. */
export function parseTurnoverJson(text) {
  return JSON.parse(text.replace(/"(?:\\.|[^"\\])*"|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?/g,
    token => token.startsWith('"') ? token : JSON.stringify(token)))
}

/** 서버가 반올림한 십진수 원문에 숫자 변환 없이 천 단위 구분 기호를 붙인다. */
export function formatTurnoverMetric(value) {
  if (value === null) return null
  const [integer, fraction] = String(value).split('.')
  return integer.replace(/\B(?=(\d{3})+(?!\d))/g, ',') + (fraction === undefined ? '' : `.${fraction}`)
}
