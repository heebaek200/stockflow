import { useId } from 'react'

/** Gives account entry screens a shared header, navigation and content region. */
export function Layout({ children }) {
  return (
    <div className="min-h-screen">
      <header className="border-b border-[#dce4dc] bg-white/80">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-4 px-5 py-5">
          <a className="text-xl font-bold tracking-tight text-[#193c2b]" href="/login">StockFlow</a>
          <nav aria-label="계정 메뉴" className="flex gap-5 text-sm font-medium">
            <a href="/login">로그인</a>
            <a href="/signup">점주 가입</a>
          </nav>
        </div>
      </header>
      <main className="mx-auto max-w-lg px-5 py-12 sm:py-20">{children}</main>
    </div>
  )
}

/** Associates validation feedback and a visible label with one input. */
export function Field({ label, error, ...input }) {
  const id = useId()
  return (
    <div className="space-y-1">
      <label htmlFor={id} className="block text-sm font-semibold">{label}</label>
      <input id={id} {...input} aria-invalid={Boolean(error)} aria-describedby={error ? id + '-error' : undefined}
        className="w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5 outline-offset-2 focus-visible:outline-2 focus-visible:outline-[#326047] disabled:bg-[#edf1ec]" />
      {error && <p id={id + '-error'} className="text-sm text-[#912f28]">{error}</p>}
    </div>
  )
}

/** Renders the common primary and secondary form actions. */
export function Button({ children, secondary, ...props }) {
  const theme = secondary ? 'border border-[#9cb6a3] bg-white text-[#204d35]' : 'bg-[#204d35] text-white'
  return <button {...props} className={`rounded-lg px-4 py-2.5 text-sm font-semibold ${theme} disabled:opacity-50`}>{children}</button>
}

/** Announces asynchronous feedback with the appropriate level of urgency. */
export function Message({ error, children }) {
  if (!children) return null
  return <p role={error ? 'alert' : 'status'} className={`rounded-lg p-3 text-sm ${error ? 'bg-red-50 text-red-900' : 'bg-[#e8f2e8] text-[#204d35]'}`}>{children}</p>
}
