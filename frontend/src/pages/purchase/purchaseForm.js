import { t } from '../../i18n/index.js'
import { ApiError } from '../../api/ApiError.js'

const maxLong = 9223372036854775807n
export const canChangePurchase = account => account?.role === 'OWNER' && account?.ownerContext?.entitlementState === 'ACTIVE'
export function invalid(fields) {
  throw new ApiError(400, { code: 'VALIDATION_FAILED', message: t("inventoryentry.pleaseCheckTheInputValues"), messageKey: "inventoryentry.pleaseCheckTheInputValues",
    errors: Object.entries(fields).map(([field, message]) => ({ field, message })) })
}
function positive(value) {
  return /^[0-9]+$/.test(String(value)) && BigInt(value) > 0n && BigInt(value) <= maxLong
}
export function validDate(value) {
  return /^\d{4}-\d{2}-\d{2}$/.test(value) && value.slice(0, 4) !== '0000'
    && !Number.isNaN(Date.parse(value)) && new Date(value).toISOString().slice(0, 10) === value
}
export function validateSupplier(values) {
  const name = values.name.trim(), contact = values.contact.trim() || null
  const errors = {}
  if (!name || name.length > 150) errors.name = t("purchaseform.enterANameOf1To150Characters")
  if (contact?.length > 255) errors.contact = t("purchaseform.contactDetailsMustNotExceed255Characters")
  if (Object.keys(errors).length) invalid(errors)
  return { name, contact }
}
/** 기존 발주의 비활성 참조만 수정 선택지에 보존한다. */
export function referenceOptions(active, previous = []) {
  const ids = new Set(active.map(row => String(row.id)))
  return [...active, ...previous.filter(row => !ids.has(String(row.id))).map(row => ({ ...row, inactive: true }))]
}
export function validateOrder(values, suppliers, items, previousOrder) {
  const errors = {}, seen = new Set()
  if (!validDate(values.orderedOn)) errors.orderedOn = t("purchaseform.enterAValidOrderDate")
  if (!positive(values.supplierId) || !suppliers.some(row => String(row.id) === values.supplierId)) errors.supplierId = t("purchaseform.checkTheAvailableSuppliers")
  if (!values.items.length) errors.items = t("purchaseform.addAtLeastOneItem")
  values.items.forEach((row, index) => {
    if (!positive(row.itemId) || !items.some(item => String(item.id) === row.itemId)) errors[`items[${index}].itemId`] = t("purchaseform.checkAvailableItems")
    else if (seen.has(row.itemId)) errors[`items[${index}].itemId`] = t("purchaseform.theSameItemCannotBeSelectedTwice")
    seen.add(row.itemId)
    if (!positive(row.quantity)) errors[`items[${index}].quantity`] = t("purchaseform.enterAnIntegerQuantityFrom1To9223372036854775807")
    const previous = previousOrder?.items.find(item => String(item.itemId) === row.itemId)
    if (previous && previous.baseUnit == null && String(previous.quantity) !== row.quantity)
      errors[`items[${index}].quantity`] = t("purchaseform.quantityCannotBeChangedWhenTheSavedUnitIs")
  })
  if (Object.keys(errors).length) invalid(errors)
  return { supplierId: BigInt(values.supplierId).toString(), orderedOn: values.orderedOn,
    items: values.items.map(({ itemId, quantity }) => ({ itemId: BigInt(itemId).toString(), quantity: BigInt(quantity).toString() })) }
}
