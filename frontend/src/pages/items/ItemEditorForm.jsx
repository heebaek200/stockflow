import { t } from '../../i18n/index.js'
import { useId, useState } from 'react'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { baseUnits, itemFormValues, itemKinds, validateItemForm } from './itemForm.js'
import { kindLabels, unitLabels } from './itemDisplay.js'

/** 등록·수정 입력을 관리하고 검증 결과를 부모 화면의 저장 함수에 전달한다. */
export function ItemEditorForm({ item, onSave, onCancel, disabled = false, disabledMessage, inDialog = false }) {
    const [values, setValues] = useState(() => itemFormValues(item))
    const save = useRequestState()
    const editing = item != null

    function change(event) {
        const { name, value } = event.target
        setValues(current => ({ ...current, [name]: value }))
        save.clearError()
    }

    function submit(event) {
        event.preventDefault()
        if (disabled || save.pending) return

        return save.run(() => onSave(validateItemForm(values)))
    }

    function fieldError(name) {
        const error = save.error
        if (error?.fields?.[name]) return error.fields[name]

        // 이 폼의 생성·수정 계약에서는 CONFLICT가 활성 품목명 중복을 뜻한다.
        if (name === 'name' && error?.code === 'CONFLICT') {
            return t("itemeditorform.anActiveItemWithTheSameNameAlreadyExists")
        }
        if (name === 'baseUnit' && error?.code === 'ITEM_UNIT_LOCKED') {
            return t("itemeditorform.theBaseUnitCannotBeChangedForAnItem")
        }
        return undefined
    }

    return (
        <form className={inDialog ? 'grid gap-4' : 'panel'} onSubmit={submit}>
            {!inDialog && <h2 className="text-xl font-bold">{editing ? t("itemdialog.editItem") : t("itemdialog.addItem")}</h2>}
            <fieldset disabled={disabled || save.pending} className="grid min-w-0 grid-cols-2 gap-3 text-sm [&>div]:min-w-0">
                <div className="col-span-2">
                    <TextField label={t("entryhistory.itemName")} name="name" type="text" required maxLength={150}
                               value={values.name} onChange={change} error={fieldError('name')} />
                </div>
                <ItemSelect label={t("itemeditorform.itemType")} name="itemKind" options={itemKinds} labels={kindLabels}
                            value={values.itemKind} onChange={change} error={fieldError('itemKind')} />
                <ItemSelect label={t("itemeditorform.baseUnit")} name="baseUnit" options={baseUnits} labels={unitLabels}
                            value={values.baseUnit} onChange={change} error={fieldError('baseUnit')} />
                <div className="col-span-2">
                    <TextField label={t("itemeditorform.defaultSalesUnitPriceKrw")} name="defaultSaleUnitPrice" type="text"
                               inputMode="numeric" pattern="[0-9]+" value={values.defaultSaleUnitPrice}
                               onChange={change} error={fieldError('defaultSaleUnitPrice')} />
                </div>
                <StockThresholdFields values={values} onChange={change} fieldError={fieldError} />
            </fieldset>
            {disabledMessage ? <StatusMessage error>{disabledMessage}</StatusMessage> : <FormError error={save.error} />}
            <div className="flex flex-row-reverse flex-wrap gap-3 border-t border-line pt-4">
                <Button type="submit" disabled={disabled || save.pending}>
                    {save.pending ? t("ownerboardpage.saving") : editing ? t("itemeditorform.saveChanges") : t("itemdialog.addItem")}
                </Button>
                {onCancel && <Button secondary disabled={save.pending} onClick={onCancel}>{t("dialogs.cancel")}</Button>}
            </div>
        </form>
    )
}

/** 빈 기준은 설정하지 않고 선택한 기준 단위로 수량을 입력한다. */
function StockThresholdFields({ values, onChange, fieldError }) {
    const unit = values.baseUnit ? ` (${unitLabels[values.baseUnit]})` : ''
    return (
        <>
            <TextField label={t("itemeditorform.lowStockThreshold", { v0: unit })} name="shortageThreshold" type="text" inputMode="numeric"
                       value={values.shortageThreshold} onChange={onChange} error={fieldError('shortageThreshold')} />
            <TextField label={t("itemeditorform.excessStockThreshold", { v0: unit })} name="overstockThreshold" type="text" inputMode="numeric"
                       value={values.overstockThreshold} onChange={onChange} error={fieldError('overstockThreshold')} />
            <p className="text-sm text-muted col-span-2">{t("itemeditorform.leaveUnusedStockAlertThresholdsBlank")}</p>
        </>
    )
}

/** 선택 필드의 레이블과 서버 오류를 입력 요소에 연결한다. */
function ItemSelect({ label, name, options, labels, value, onChange, error }) {
    const id = useId()

    return (
        <div className="space-y-1">
            <label htmlFor={id} className="block text-sm font-semibold">{label}</label>
            <select id={id} name={name} required value={value} onChange={onChange}
                    aria-invalid={Boolean(error)} aria-describedby={error ? `${id}-error` : undefined}
                    className="field">
                <option value="">{t("itemeditorform.pleaseSelect")}</option>
                {options.map(option => <option key={option} value={option}>{labels?.[option] ?? option}</option>)}
            </select>
            {error && <p id={`${id}-error`} className="text-sm text-danger">{error}</p>}
        </div>
    )
}
