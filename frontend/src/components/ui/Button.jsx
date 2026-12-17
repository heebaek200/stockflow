/** 공통 버튼 스타일을 적용하며 기본 동작은 폼을 제출하지 않는 버튼이다. */
export function Button({ children, secondary = false, danger = false, type = 'button', className = '', ...props }) {
  const theme = danger ? 'action-danger' : secondary ? 'action-secondary' : 'action-primary'
  return <button {...props} type={type} className={`action ${theme} ${className}`}>{children}</button>
}
