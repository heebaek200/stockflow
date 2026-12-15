import { useId, useLayoutEffect, useRef, useState } from 'react'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { referenceOptions, validateOrder, validateSupplier } from './purchaseForm.js'
import { editSupplierContact, formatSupplierContact } from './supplierContact.js'

export function PurchaseSelect({ label, options, error, ...props }) {
  const id = useId()
  return <div className="min-w-0 space-y-1"><label htmlFor={id} className="block text-sm font-semibold">{label}</label>
    <select id={id} {...props} aria-invalid={Boolean(error)} aria-describedby={error ? `${id}-error` : undefined}
      className="w-full rounded-lg border border-[#c9d6cb] bg-white px-3 py-2.5">
      <option value="">선택해 주세요</option>
      {options.map(row => <option key={row.id} value={row.id} disabled={row.disabled}>{row.name}{row.baseUnit ? ` · ${row.baseUnit}` : ''}{row.inactive ? ' (비활성 · 기존 참조)' : ''}</option>)}
    </select>{error && <p id={`${id}-error`} className="text-sm text-[#912f28]">{error}</p>}</div>
}

export function SupplierForm({ supplier, onSave, onCancel, isMutationPending, disabled }) {
  const [values, setValues] = useState({ name: supplier?.name ?? '', contact: formatSupplierContact(supplier?.contact ?? '') })
  const save = useRequestState()
  const contactInput = useRef(null)
  const contactCursor = useRef(null)
  useLayoutEffect(() => {
    if (contactCursor.current !== null) {
      contactInput.current?.setSelectionRange(contactCursor.current, contactCursor.current)
      contactCursor.current = null
    }
  })
  function change(event) {
    const { name, value, selectionStart } = event.target
    if (name === 'contact' && !event.nativeEvent.isComposing) {
      const edited = editSupplierContact(values.contact, value, selectionStart ?? value.length, event.nativeEvent.inputType)
      contactCursor.current = edited.cursor
      setValues({ ...values, contact: edited.value })
    } else setValues({ ...values, [name]: value })
    save.clearError()
  }
  async function submit(event) {
    event.preventDefault()
    if (save.pending || disabled || isMutationPending?.()) return
    await save.run(() => onSave(validateSupplier(values)))
  }
  return <form className="panel" onSubmit={submit} noValidate>
    <h2 className="text-xl font-bold">{supplier ? '거래처 수정' : '거래처 등록'}</h2>
    <fieldset disabled={save.pending || disabled} className="grid gap-4 sm:grid-cols-2">
      <TextField label="이름" name="name" required maxLength={150} value={values.name} onChange={change} error={save.error?.fields?.name} />
      <TextField label="연락처" name="contact" ref={contactInput} maxLength={255} value={values.contact} onChange={change} error={save.error?.fields?.contact} />
    </fieldset><FormError error={save.error} />
    <div className="flex gap-3"><Button type="submit" disabled={save.pending || disabled}>거래처 저장</Button>
      <Button secondary disabled={save.pending} onClick={onCancel}>취소</Button></div>
  </form>
}

export function OrderForm({ order, suppliers, items, onSave, onCancel, isMutationPending, disabled }) {
  const [values, setValues] = useState(() => ({ supplierId: String(order?.supplierId ?? ''), orderedOn: order?.orderedOn ?? '',
    items: order ? order.items.map(row => ({ itemId: String(row.itemId), quantity: String(row.quantity) })) : [{ itemId: '', quantity: '' }] }))
  const save = useRequestState()
  const supplierOptions = referenceOptions(suppliers, order ? [{ id: order.supplierId, name: order.supplierName }] : [])
  const itemOptions = referenceOptions(items, order?.items.map(row => ({ id: row.itemId, name: row.itemName })) ?? []).map(item => {
    const previous = order?.items.find(row => String(row.itemId) === String(item.id))
    return previous ? { ...item, baseUnit: previous.baseUnit, name: previous.baseUnit == null ? `${item.name} · 단위 확인 불가` : item.name } : item
  })
  function change(name, value) { setValues(current => ({ ...current, [name]: value })); save.clearError() }
  function changeRow(index, name, value) {
    const previous = name === 'itemId' ? order?.items.find(item => String(item.itemId) === value && item.baseUnit == null) : undefined
    change('items', values.items.map((row, i) => i === index
      ? { ...row, [name]: value, ...(previous ? { quantity: String(previous.quantity) } : {}) } : row))
  }
  async function submit(event) {
    event.preventDefault()
    if (save.pending || disabled || isMutationPending?.()) return
    await save.run(() => onSave(validateOrder(values, supplierOptions, itemOptions, order)))
  }
  return <form className="panel" onSubmit={submit} noValidate>
    <h2 className="text-xl font-bold">{order ? '발주 수정' : '발주 등록'}</h2>
    <p className="text-sm text-[#405b48]">발주 기록은 실입고와 별개이며 현재고에 반영되지 않습니다. 비활성 대상은 기존 발주 수정에서만 유지할 수 있습니다.</p>
    <fieldset disabled={save.pending || disabled} className="space-y-4">
      <PurchaseSelect label="거래처" name="supplierId" required options={supplierOptions.map(row => ({ ...row, name: `${row.name} · ${row.contact ?? '연락처 없음'}` }))} value={values.supplierId}
        onChange={event => change('supplierId', event.target.value)} error={save.error?.fields?.supplierId} />
      <TextField label="발주일" name="orderedOn" type="date" required value={values.orderedOn}
        onChange={event => change('orderedOn', event.target.value)} error={save.error?.fields?.orderedOn} />
      {values.items.map((row, index) => <div key={index} className="grid min-w-0 items-start gap-3 rounded-lg border border-[#dce4dc] p-3 sm:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto]">
        <PurchaseSelect label={`품목 ${index + 1}`} name={`items[${index}].itemId`} required value={row.itemId}
          options={itemOptions.map(item => ({ ...item, disabled: values.items.some((other, i) => i !== index && other.itemId === String(item.id)) }))}
          onChange={event => changeRow(index, 'itemId', event.target.value)} error={save.error?.fields?.[`items[${index}].itemId`]} />
        <div className="min-w-0 break-words"><TextField label={`수량 ${index + 1}`} name={`items[${index}].quantity`} required inputMode="numeric" value={row.quantity}
          disabled={Boolean(order?.items.some(item => String(item.itemId) === row.itemId && item.baseUnit == null))}
          onChange={event => changeRow(index, 'quantity', event.target.value)} error={save.error?.fields?.[`items[${index}].quantity`]} /></div>
        <div className="sm:pt-6"><Button secondary disabled={values.items.length === 1} onClick={() => change('items', values.items.filter((_, i) => i !== index))}>품목 {index + 1} 제거</Button></div>
      </div>)}
      {save.error?.fields?.items && <p role="alert">{save.error.fields.items}</p>}
      <Button secondary onClick={() => change('items', [...values.items, { itemId: '', quantity: '' }])}>품목 추가</Button>
    </fieldset><FormError error={save.error} />
    <div className="flex gap-3"><Button type="submit" disabled={save.pending || disabled}>발주 저장</Button>
      <Button secondary disabled={save.pending} onClick={onCancel}>취소</Button></div>
  </form>
}
