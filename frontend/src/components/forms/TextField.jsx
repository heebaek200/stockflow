import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import { localizeUi } from '../../i18n/catalog.js'

/** 입력란을 화면에 보이는 레이블 및 해당 필드의 오류 메시지와 연결한다. */
export function TextField({ label, error, suffix, id: providedId, className = '', ...input }) {
  useTranslation()
  const generatedId = useId()
  const id = providedId ?? generatedId
  const description = [input['aria-describedby'], suffix && id + '-unit', error && id + '-error'].filter(Boolean).join(' ')
  const control = <input id={id} {...input} aria-invalid={Boolean(error)} aria-describedby={description || undefined}
    className={`field ${suffix ? 'pr-12' : ''} ${className}`} />
  return (
    <div className="space-y-1">
      <label htmlFor={id} className="block text-sm font-semibold">{label}</label>
      {suffix ? <div className="relative">
        {control}
        <span id={id + '-unit'} className="pointer-events-none absolute inset-y-0 right-3 flex items-center text-sm font-semibold text-muted">{suffix}</span>
      </div> : control}
      {error && <p id={id + '-error'} className="text-sm text-danger">{localizeUi(error)}</p>}
    </div>
  )
}
