import { ApiError } from '../../api/ApiError.js'

const maxLong = 9223372036854775807n
export const canChangePurchase = account => account?.role === 'OWNER' && account?.ownerContext?.entitlementState === 'ACTIVE'
export function invalid(fields) {
  throw new ApiError(400, { code: 'VALIDATION_FAILED', message: '입력값을 확인해 주세요.',
    errors: Object.entries(fields).map(([field, message]) => ({ field, message })) })
}
function positive(value) {
  return /^[0-9]+$/.test(String(value)) && BigInt(value) > 0n && BigInt(value) <= maxLong
}
/** 산출 불가 또는 추가 발주가 불필요한 결과를 제외하고 품목과 기준 단위 수량의 유효성을 확인한다. */
export function canTransferRecommendation(result) {
  return positive(result?.itemId)
    && positive(result?.recommendedQuantity)
    && ['EA', 'G', 'ML'].includes(result?.unit)
}
/** 계정·점포 확인과 자동 입력에 필요한 값만 추려 예정 입고일이 실제 발주일로 넘어가지 않도록 한다. */
export function createRecommendationTransfer(result, storeId, accountId) {
  if (!canTransferRecommendation(result)) return null
  return {
    accountId: String(accountId),
    storeId: String(storeId),
    itemId: String(result.itemId),
    recommendedQuantity: String(result.recommendedQuantity),
    unit: result.unit,
  }
}
/** 추천 당시와 현재의 계정·점포·품목·단위를 대조해 수량을 그대로 사용할 수 없으면 사유를 반환한다. */
export function recommendationTransferError(recommendation, storeId, account, item) {
  if (!canChangePurchase(account)) {
    return '발주 등록 권한이 없습니다.'
  }
  if (!canTransferRecommendation(recommendation)) {
    return '발주에 사용할 수 없는 추천 결과입니다.'
  }
  if (String(recommendation.accountId) !== String(account.accountId)) {
    return '추천을 산출한 계정과 현재 계정이 다릅니다.'
  }
  if (String(recommendation.storeId) !== String(storeId)) {
    return '추천을 산출한 점포와 현재 점포가 다릅니다.'
  }
  if (!item || String(item.id) !== String(recommendation.itemId)) {
    return '추천 품목을 더 이상 사용할 수 없습니다.'
  }
  if (item.baseUnit !== recommendation.unit) {
    return '품목의 기준 단위가 변경되었습니다. 다시 추천을 산출해 주세요.'
  }
  return null
}
export function validDate(value) {
  return /^\d{4}-\d{2}-\d{2}$/.test(value) && value.slice(0, 4) !== '0000'
    && !Number.isNaN(Date.parse(value)) && new Date(value).toISOString().slice(0, 10) === value
}
export function validateSupplier(values) {
  const name = values.name.trim(), contact = values.contact.trim() || null
  const errors = {}
  if (!name || name.length > 150) errors.name = '이름을 1~150자로 입력해 주세요.'
  if (contact?.length > 255) errors.contact = '연락처를 255자 이내로 입력해 주세요.'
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
  if (!validDate(values.orderedOn)) errors.orderedOn = '올바른 발주일을 입력해 주세요.'
  if (!positive(values.supplierId) || !suppliers.some(row => String(row.id) === values.supplierId)) errors.supplierId = '선택 가능한 거래처를 확인해 주세요.'
  if (!values.items.length) errors.items = '품목을 한 개 이상 추가해 주세요.'
  values.items.forEach((row, index) => {
    if (!positive(row.itemId) || !items.some(item => String(item.id) === row.itemId)) errors[`items[${index}].itemId`] = '선택 가능한 품목을 확인해 주세요.'
    else if (seen.has(row.itemId)) errors[`items[${index}].itemId`] = '같은 품목을 중복 선택할 수 없습니다.'
    seen.add(row.itemId)
    if (!positive(row.quantity)) errors[`items[${index}].quantity`] = '수량은 1~9223372036854775807의 정수로 입력해 주세요.'
    const previous = previousOrder?.items.find(item => String(item.itemId) === row.itemId)
    if (previous && previous.baseUnit == null && String(previous.quantity) !== row.quantity)
      errors[`items[${index}].quantity`] = '저장 단위를 확인할 수 없는 상세의 수량은 변경할 수 없습니다.'
  })
  if (Object.keys(errors).length) invalid(errors)
  return { supplierId: BigInt(values.supplierId).toString(), orderedOn: values.orderedOn,
    items: values.items.map(({ itemId, quantity }) => ({ itemId: BigInt(itemId).toString(), quantity: BigInt(quantity).toString() })) }
}
