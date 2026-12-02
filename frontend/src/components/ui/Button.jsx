/** 공통 버튼 스타일을 적용하며 기본 동작은 폼을 제출하지 않는 버튼이다. */
export function Button({ children, secondary = false, type = 'button', ...props }) {
  const theme = secondary ? 'border border-[#9cb6a3] bg-white text-[#204d35]' : 'bg-[#204d35] text-white'
  return <button {...props} type={type} className={`rounded-lg px-4 py-2.5 text-sm font-semibold ${theme} disabled:opacity-50`}>{children}</button>
}
