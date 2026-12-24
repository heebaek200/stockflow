const tones = {
  info: 'border-transparent bg-info-soft text-info',
  loading: 'border-transparent bg-info-soft text-info',
  empty: 'border-dashed border-control bg-canvas text-muted',
  success: 'border-transparent bg-highlight text-accent',
  warning: 'border-warning-line bg-warning-soft text-warning',
  error: 'border-danger-line bg-danger-soft text-danger',
}

/** 기존 error·warning 속성을 우선하며 처리 단계와 업무 상태의 문구는 호출부가 제공한다. */
export function StatusMessage({ error = false, warning = false, kind = 'info', traceId, children }) {
  if (!children) return null
  const tone = error ? 'error' : warning ? 'warning' : kind
  const role = tone === 'error' ? 'alert' : 'status'
  const style = `rounded-control border p-3 text-sm [overflow-wrap:anywhere] ${tones[tone]}`
  if ((tone === 'error' || tone === 'warning') && typeof traceId === 'string' && traceId.trim()) {
    return <div className={style}>
      <p role={role}>{children}</p>
      <details key={traceId} className="mt-2 text-xs">
        <summary className="w-fit cursor-pointer font-semibold underline">문의용 상세</summary>
        <p className="mt-1">문의 시 요청 추적 ID: <code className="whitespace-pre-wrap">{traceId}</code></p>
      </details>
    </div>
  }
  return <p role={role} className={style}>
    {tone === 'loading' && <span aria-hidden="true" className="mr-2 inline-block size-3 rounded-full border-2 border-current border-t-transparent motion-safe:animate-spin" />}
    {children}
  </p>
}

/** 표와 상세의 상태명을 짧게 강조한다. 상태명은 색상 없이도 구분할 수 있어야 한다. */
export function StatusBadge({ kind = 'info', children }) {
  return <span className={`inline-flex w-fit items-center rounded-control border px-2 py-1 text-xs font-bold ${tones[kind]}`}>{children}</span>
}
