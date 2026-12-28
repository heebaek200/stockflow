import { t } from '../../i18n/index.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'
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
import { referenceOptions, validateOrder, validateSupplier } from './purchaseForm.js'
import { editSupplierContact, formatSupplierContact } from './supplierContact.js'

/** 선택할 수 없게 된 대상도 새로 고른 값과 혼동하지 않도록 표시한다. */
export function PurchaseSelect({ label, options, error, translateNames = false, ...props }) {
  const id = useId()
  return <div className="min-w-0 space-y-1"><label htmlFor={id} className="block text-sm font-semibold">{label}</label>
    <select id={id} {...props} aria-invalid={Boolean(error)} aria-describedby={error ? `${id}-error` : undefined}
      className="field">
      <option value="">{t("itemeditorform.pleaseSelect")}</option>
      {props.value && !options.some(row => String(row.id) === props.value) &&
        <option value={props.value} disabled>{t("purchaseforms.unavailableSelectAgain")}</option>}
      {options.map(row => <option key={row.id} value={row.id} disabled={row.disabled}>{translateNames ? <TranslatedItemName item={row} option /> : row.name}{row.baseUnit ? ` · ${unitLabels[row.baseUnit] ?? row.baseUnit}` : ''}{row.inactive ? " " + t("purchaseforms.inactiveExistingReference") : ''}</option>)}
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
  return <form className="entry-form" aria-label={supplier ? t("purchaseforms.editSupplier") : t("purchaseforms.addSupplier")} onSubmit={submit} noValidate>
    <fieldset disabled={save.pending || disabled} className="entry-form">
      <TextField label={t("purchaseforms.name")} name="name" required maxLength={150} value={values.name} onChange={change} error={save.error?.fields?.name} />
      <TextField label={t("purchaseforms.contactDetails")} name="contact" placeholder={t("purchaseforms.phoneEmailOrContactPerson")} ref={contactInput} maxLength={255} value={values.contact} onChange={change} error={save.error?.fields?.contact} />
    </fieldset><FormError error={save.error} />
    <div className="purchase-actions">
      {deleteAction}
      <Button secondary disabled={save.pending || isMutationPending?.()} onClick={onCancel}>{t("dialogs.cancel")}</Button>
      <Button type="submit" disabled={save.pending || disabled}><Icon name="check" size={16} />{t("purchaseforms.saveSupplier")}</Button>
    </div>
  </form>
}

/** 기존 기록은 당시 수량과 단위를 유지하며 신규 발주는 한국 업무일로 시작한다. */
function orderDraft(order) {
  return { supplierId: String(order?.supplierId ?? ''), orderedOn: order?.orderedOn ?? koreaBusinessDate(),
    items: order ? order.items.map(row => ({ itemId: String(row.itemId), quantity: String(row.quantity) }))
      : [{ itemId: '', quantity: '' }] }
}

/** 수정 중인 발주와 새 발주 초안을 별도로 유지한다. */
export function OrderForm({ order, storeId, suppliers, items, onSave, onCancel, isMutationPending, disabled, deleteAction }) {
  const [values, setValues] = useState(() => orderDraft(order))
  const save = useRequestState()
  const confirm = useConfirmEntry(order?.id ?? storeId)
  const supplierOptions = referenceOptions(suppliers, order ? [{ id: order.supplierId, name: order.supplierName }] : [])
  const itemOptions = referenceOptions(items, order?.items.map(row => ({ id: row.itemId, name: row.itemName })) ?? []).map(item => {
    const previous = order?.items.find(row => String(row.itemId) === String(item.id))
    return previous ? { ...item, baseUnit: previous.baseUnit, name: previous.baseUnit == null ? t("purchaseforms.unitUnknown", { v0: item.name }) : item.name } : item
  })
  function change(name, value) { setValues(current => ({ ...current, [name]: value })); save.clearError() }
  function changeRow(index, name, value) {
    const previous = name === 'itemId' ? order?.items.find(item => String(item.itemId) === value && item.baseUnit == null) : undefined
    change('items', values.items.map((row, i) => i === index
      ? { ...row, [name]: value, ...(previous ? { quantity: String(previous.quantity) } : {}) } : row))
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
      return [item.name, formatAmount(row.quantity, item.baseUnit ?? " " + t("purchaseforms.unitUnknownContext557"))]
    })
    const target = supplier.name + (supplier.contact ? ' · ' + formatSupplierContact(supplier.contact) : '')
    if (!await confirm(order ? t("purchaseforms.editOrder") : t("layoutnavigation.purchaseOrders"), [[t("layoutnavigation.supplier"), target], [t("purchaseforms.orderDate"), body.orderedOn], ...lines])) return
    await save.run(async () => {
      await onSave(body)
      if (!order) reset()
    })
  }

  function reset() {
    setValues(orderDraft())
    save.clearError()
  }

  const noChoices = !supplierOptions.length || !itemOptions.length
  return <form className="entry-form order-form" aria-label={order ? t("purchaseforms.editOrder") : t("purchaseforms.addOrder")} onSubmit={submit} noValidate>
    {!supplierOptions.length && <StatusMessage kind="empty">{t("purchaseforms.registerASupplierFirst")}</StatusMessage>}
    {!itemOptions.length && <StatusMessage kind="empty">{t("purchaseforms.noItemsAvailableToOrder") + " "}<a href={`/stores/${storeId}/items`} className="font-bold underline">{t("purchaseforms.registerItem")}</a></StatusMessage>}
    <fieldset disabled={save.pending || disabled || noChoices} className="entry-form">
      <div className="order-fields">
        <PurchaseSelect label={t("layoutnavigation.supplier")} name="supplierId" required options={supplierOptions.map(row => ({
          ...row, name: `${row.name} · ${formatSupplierContact(row.contact ?? '') || t("purchaseforms.noContactDetails")}`,
        }))} value={values.supplierId} onChange={event => change('supplierId', event.target.value)}
          error={save.error?.fields?.supplierId} />
        <TextField label={t("purchaseforms.orderDate")} name="orderedOn" type="date" required value={values.orderedOn}
          onChange={event => change('orderedOn', event.target.value)} error={save.error?.fields?.orderedOn} />
      </div>
      {values.items.map((row, index) => {
        const field = `items[${index}]`
        const selected = itemOptions.find(item => String(item.id) === row.itemId)
        const unknown = order?.items.some(item => String(item.itemId) === row.itemId && item.baseUnit == null)
        return <fieldset key={index} className="receipt-line items-start">
          <legend className="sr-only">{t("purchaseforms.orderItems") + " "}{index + 1}</legend>
          <PurchaseSelect translateNames label={t("purchaseforms.item", { v0: index + 1 })} name={field + '.itemId'} required value={row.itemId}
            options={itemOptions.map(item => ({ ...item, disabled: values.items.some((other, i) => i !== index && other.itemId === String(item.id)) }))}
            onChange={event => changeRow(index, 'itemId', event.target.value)} error={save.error?.fields?.[field + '.itemId']} />
          <TextField label={selected?.baseUnit ? t("purchaseforms.quantity", { v0: index + 1, v1: unitLabels[selected.baseUnit] }) : t("purchaseforms.quantityContext568", { v0: index + 1 })}
            name={field + '.quantity'} required inputMode="numeric" value={row.quantity} disabled={Boolean(unknown)}
            onChange={event => changeRow(index, 'quantity', event.target.value)} error={save.error?.fields?.[field + '.quantity']} />
          <Button secondary disabled={values.items.length === 1} onClick={() => change('items', values.items.filter((_, i) => i !== index))}>
            <Icon name="close" size={16} /><span className="sr-only">{t("headernotifications.item") + " "}{index + 1}{" " + t("purchaseforms.remove")}</span>
          </Button>
          {selected && !selected.inactive && <div className="line-stock">
            <StockHint key={row.itemId} itemId={row.itemId} storeId={storeId} />
          </div>}
          {unknown && <p className="col-span-full text-sm text-warning">{t("purchaseforms.savedUnitUnknownExistingQuantityCannotBeChanged")}</p>}
        </fieldset>
      })}
      <div>
        <Button secondary className="w-full" onClick={() => change('items', [...values.items, { itemId: '', quantity: '' }])}>
          <Icon name="plus" size={16} />{t("purchaseforms.addAnotherItem")}</Button>
        <p className="entry-hint">{t("purchaseforms.orderRecordsDoNotAffectCurrentStockRecordA")}</p>
      </div>
      {save.error?.fields?.items && <StatusMessage error>{save.error.fields.items}</StatusMessage>}
    </fieldset>
    <FormError error={save.error} />
    {order ? <div className="purchase-actions">
      {deleteAction}
      <Button secondary disabled={save.pending || isMutationPending?.()} onClick={onCancel}>{t("dialogs.cancel")}</Button>
      <Button type="submit" disabled={save.pending || disabled || noChoices}><Icon name="check" size={16} />{t("purchaseforms.saveOrder")}</Button>
    </div> : <EntryActions title={t("layoutnavigation.purchaseOrders")} onReset={reset} pending={save.pending} disabled={disabled || noChoices} />}
  </form>
}
