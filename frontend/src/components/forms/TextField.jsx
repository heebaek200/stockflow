import { useId } from 'react'

/** 입력란을 화면에 보이는 레이블 및 해당 필드의 오류 메시지와 연결한다. */
export function TextField({ label, error, ...input }) {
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
