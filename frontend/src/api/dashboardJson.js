/** JSON 문자열 토큰은 유지하고 안전 정수 범위를 넘는 정수 토큰만 문자열로 보존한다. */
export function parseDashboardJson(text) {
  const preserved = text.replace(/"(?:\\.|[^"\\])*"|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?/g, token =>
    /^-?\d+$/.test(token) && !Number.isSafeInteger(Number(token)) ? JSON.stringify(token) : token)
  return JSON.parse(preserved)
}
