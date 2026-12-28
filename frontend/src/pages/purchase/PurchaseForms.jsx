import { useId, useLayoutEffect, useRef, useState } from 'react'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { EntryActions, useConfirmEntry } from '../inventory/EntryLayout.jsx'
import { StockHint } from '../inventory/StockHint.jsx'
import { formatAmount, unitLabels } from '../items/itemDisplay.js'
import { koreaBusinessDate } from '../stores/recommendationSettingsState.js'
import { useRequestState } from '../../hooks/useRequestState.js'
import { invalid, referenceOptions, validateOrder, validateSupplier } from './purchaseForm.js'
import { editSupplierContact, formatSupplierContact } from './supplierContact.js'
import { validateRecommendationTransfer } from './recommendationValidation.js'

/** 선택할 수 없게 된 대상도 새로 고른 값과 혼동하지 않도록 표시한다. */
export function PurchaseSelect({ label, options, error, ...props }) {
  const id = useId()
  return <div className="min-w-0 space-y-1"><label htmlFor={id} className="block text-sm font-semibold">{label}</label>
    <select id={id} {...props} aria-invalid={Boolean(error)} aria-describedby={error ? `${id}-error` : undefined}
      className="field">
      <option value="">선택해 주세요</option>
      {props.value && !options.some(row => String(row.id) === props.value) &&
        <option value={props.value} disabled>선택할 수 없음 · 다시 선택해 주세요</option>}
      {options.map(row => <option key={row.id} value={row.id} disabled={row.disabled}>{row.name}{row.baseUnit ? ` · ${unitLabels[row.baseUnit] ?? row.baseUnit}` : ''}{row.inactive ? ' (비활성 · 기존 참조)' : ''}</option>)}
    </select>{error && <p id={`${id}-error`} className="text-sm text-danger">{error}</p>}</div>
}

/** 전화번호의 커서 위치와 자유 형식 연락처를 보존한다. */
export function SupplierForm({ supplier, onSave, onCancel, isMutationPending, disabled, deleteAction }) {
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
  return <form className="entry-form" aria-label={supplier ? '거래처 수정' : '거래처 등록'} onSubmit={submit} noValidate>
    <fieldset disabled={save.pending || disabled} className="entry-form">
      <TextField label="이름" name="name" required maxLength={150} value={values.name} onChange={change} error={save.error?.fields?.name} />
      <TextField label="연락처" name="contact" placeholder="전화번호, 이메일 또는 담당자" ref={contactInput} maxLength={255} value={values.contact} onChange={change} error={save.error?.fields?.contact} />
    </fieldset>{!['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(save.error?.code) && <FormError error={save.error} />}
    <div className="purchase-actions">
      {deleteAction}
      <Button secondary disabled={save.pending || isMutationPending?.()} onClick={onCancel}>취소</Button>
      <Button type="submit" disabled={save.pending || disabled}><Icon name="check" size={16} />거래처 저장</Button>
    </div>
  </form>
}

/** 추천 초안에는 품목과 수량만 채워 거래처와 실제 발주일을 점주가 직접 선택하도록 한다. */
function orderDraft(order, recommendation) {
  if (!order && recommendation) {
    return {
      supplierId: '',
      orderedOn: '',
      items: [{
        itemId: recommendation.itemId,
        quantity: recommendation.recommendedQuantity,
        recommendation,
      }],
    }
  }
  return { supplierId: String(order?.supplierId ?? ''), orderedOn: order?.orderedOn ?? koreaBusinessDate(),
    items: order ? order.items.map(row => ({ itemId: String(row.itemId), quantity: String(row.quantity) }))
      : [{ itemId: '', quantity: '' }] }
}

/** 수정 중인 발주와 새 발주 초안을 별도로 유지한다. */
export function OrderForm({ order, storeId, suppliers, items, onSave, onCancel, isMutationPending, disabled, deleteAction,
  recommendation, onWriteDenied }) {
  const [values, setValues] = useState(() => orderDraft(order, recommendation))
  const save = useRequestState()
  const confirm = useConfirmEntry(order?.id ?? storeId)
  const validationController = useRef(null)

  useLayoutEffect(() => {
    return () => validationController.current?.abort()
  }, [])
  const supplierOptions = referenceOptions(suppliers, order ? [{ id: order.supplierId, name: order.supplierName }] : [])
  const itemOptions = referenceOptions(items, order?.items.map(row => ({ id: row.itemId, name: row.itemName })) ?? []).map(item => {
    const previous = order?.items.find(row => String(row.itemId) === String(item.id))
    return previous ? { ...item, baseUnit: previous.baseUnit, name: previous.baseUnit == null ? `${item.name} · 단위 확인 불가` : item.name } : item
  })
  function change(name, value) { setValues(current => ({ ...current, [name]: value })); save.clearError() }
  function changeRow(index, name, value) {
    const previous = name === 'itemId' ? order?.items.find(item => String(item.itemId) === value && item.baseUnit == null) : undefined
    change('items', values.items.map((row, i) => {
      if (i !== index) return row
      // 수정한 수량도 원래 추천 품목의 단위를 기준으로 하므로 다른 품목에 그대로 적용하지 않는다.
      if (name === 'itemId' && row.recommendation && row.itemId !== value) {
        return { itemId: value, quantity: '' }
      }
      return { ...row, [name]: value, ...(previous ? { quantity: String(previous.quantity) } : {}) }
    }))
  }
  /** 확인창에 표시한 거래처와 품목·수량으로만 저장한다. */
  async function submit(event) {
    event.preventDefault()
    if (save.pending || disabled || isMutationPending?.()) return
    const body = save.validate(() => validateOrder(values, supplierOptions, itemOptions, order))
    if (!body) return
    const supplier = supplierOptions.find(row => String(row.id) === values.supplierId)
    const lines = body.items.map(row => {
      const item = itemOptions.find(option => String(option.id) === row.itemId)
      return [item.name, formatAmount(row.quantity, item.baseUnit ?? ' · 단위 확인 불가')]
    })
    const target = supplier.name + (supplier.contact ? ' · ' + formatSupplierContact(supplier.contact) : '')
    if (!await confirm(order ? '발주 수정' : '발주', [['거래처', target], ['발주일', body.orderedOn], ...lines])) return
    await save.run(async () => {
      const recommendedRow = values.items.find(row => row.recommendation)
      if (recommendedRow) {
        const controller = new AbortController()
        validationController.current = controller
        try {
          const { error, denied } = await validateRecommendationTransfer(
            recommendedRow.recommendation, storeId, controller.signal
          )
          if (controller.signal.aborted) return
          if (denied) {
            onWriteDenied(denied)
            return
          }
          if (error) invalid({ items: error })
        } finally {
          validationController.current = null
        }
      }
      await onSave(body)
      if (!order) reset()
    })
  }

  function reset() {
    setValues(orderDraft())
    save.clearError()
  }

  const noChoices = !supplierOptions.length || !itemOptions.length
  return <form className="entry-form order-form" aria-label={order ? '발주 수정' : '발주 등록'} onSubmit={submit} noValidate>
    {!supplierOptions.length && <StatusMessage kind="empty">거래처를 먼저 등록해 주세요.</StatusMessage>}
    {!itemOptions.length && <StatusMessage kind="empty">발주할 품목이 없습니다. <a href={`/stores/${storeId}/items`} className="font-bold underline">품목 등록하기</a></StatusMessage>}
    <fieldset disabled={save.pending || disabled || noChoices} className="entry-form">
      <div className="order-fields">
        <PurchaseSelect label="거래처" name="supplierId" required options={supplierOptions.map(row => ({
          ...row, name: `${row.name} · ${formatSupplierContact(row.contact ?? '') || '연락처 없음'}`,
        }))} value={values.supplierId} onChange={event => change('supplierId', event.target.value)}
          error={save.error?.fields?.supplierId} />
        <TextField label="발주일" name="orderedOn" type="date" required value={values.orderedOn}
          onChange={event => change('orderedOn', event.target.value)} error={save.error?.fields?.orderedOn} />
      </div>
      {values.items.map((row, index) => {
        const field = `items[${index}]`
        const selected = itemOptions.find(item => String(item.id) === row.itemId)
        const unknown = order?.items.some(item => String(item.itemId) === row.itemId && item.baseUnit == null)
        return <fieldset key={index} className="receipt-line items-start">
          <legend className="sr-only">발주 품목 {index + 1}</legend>
          <PurchaseSelect label="품목" name={field + '.itemId'} required value={row.itemId}
            options={itemOptions.map(item => ({ ...item, disabled: values.items.some((other, i) => i !== index && other.itemId === String(item.id)) }))}
            onChange={event => changeRow(index, 'itemId', event.target.value)} error={save.error?.fields?.[field + '.itemId']} />
          <TextField label={selected?.baseUnit ? `수량 (${unitLabels[selected.baseUnit]})` : '수량'}
            name={field + '.quantity'} required inputMode="numeric" value={row.quantity} disabled={Boolean(unknown)}
            onChange={event => changeRow(index, 'quantity', event.target.value)} error={save.error?.fields?.[field + '.quantity']} />
          <Button secondary disabled={values.items.length === 1} onClick={() => change('items', values.items.filter((_, i) => i !== index))}>
            <Icon name="close" size={16} /><span className="sr-only">품목 {index + 1} 제거</span>
          </Button>
          {selected && !selected.inactive && <div className="line-stock">
            <StockHint key={row.itemId} itemId={row.itemId} storeId={storeId} />
          </div>}
          {unknown && <p className="col-span-full text-sm text-warning">저장 단위 확인 불가 · 기존 수량은 변경할 수 없습니다.</p>}
        </fieldset>
      })}
      <div>
        <Button secondary className="w-full" onClick={() => change('items', [...values.items, { itemId: '', quantity: '' }])}>
          <Icon name="plus" size={16} />품목 추가
        </Button>
        <p className="entry-hint">발주 기록은 현재고에 반영되지 않습니다. 물품을 받으면 실입고를 별도로 등록하세요.</p>
      </div>
      {save.error?.fields?.items && <StatusMessage error>{save.error.fields.items}</StatusMessage>}
    </fieldset>
    {!['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(save.error?.code) && <FormError error={save.error} />}
    {order ? <div className="purchase-actions">
      {deleteAction}
      <Button secondary disabled={save.pending || isMutationPending?.()} onClick={onCancel}>취소</Button>
      <Button type="submit" disabled={save.pending || disabled || noChoices}><Icon name="check" size={16} />발주 저장</Button>
    </div> : <EntryActions title="발주" onReset={reset} pending={save.pending} disabled={disabled || noChoices} />}
  </form>
}
