/** 성공·로딩·오류 상태를 표시하고 화면 낭독기가 상태 변화를 알릴 수 있도록 역할을 지정한다. */
export function StatusMessage({ error = false, warning = false, children }) {
  if (!children) return null
  const theme = error ? 'bg-red-50 text-red-900' : warning ? 'border border-amber-200 bg-amber-50 text-amber-900' : 'bg-[#e8f2e8] text-[#204d35]'
  return <p role={error ? 'alert' : 'status'} className={`rounded-lg p-3 text-sm ${theme}`}>{children}</p>
}
