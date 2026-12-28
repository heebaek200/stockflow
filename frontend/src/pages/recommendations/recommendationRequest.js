import { t } from '../../i18n/index.js'
import { ApiError } from '../../api/ApiError.js'
import { koreaBusinessDate } from '../stores/recommendationSettingsState.js'

/** 한 점포의 입력·결과·요청 수명을 함께 관리하고 새 조건에는 이전 결과를 노출하지 않는다. */
export function createRecommendationRequest(storeId, send) {
  let generation = 0, disposed = false
  let snapshot = { fields: { itemId: '', expectedReceiptOn: koreaBusinessDate() }, pending: false, data: null, error: null, denied: null }
  const listeners = new Set()
  const publish = value => { snapshot = value; listeners.forEach(listener => listener()) }
  return {
    subscribe: listener => { listeners.add(listener); return () => listeners.delete(listener) },
    getSnapshot: () => snapshot,
    cancel() { disposed = true; generation++ },
    change(name, value) {
      if (disposed || snapshot.pending || snapshot.fields[name] === value) return
      generation++
      publish({ ...snapshot, fields: { ...snapshot.fields, [name]: value }, data: null, error: null, notice: null })
    },
    removeUnavailable(itemId) {
      if (disposed || snapshot.pending || snapshot.fields.itemId !== itemId) return
      generation++
      publish({ ...snapshot, fields: { ...snapshot.fields, itemId: '' }, data: null, error: null,
        notice: t("recommendationrequest.theSelectedItemIsNoLongerAvailableChooseAnother") })
    },
    async run() {
      if (disposed || snapshot.pending || snapshot.denied) return
      const fields = { ...snapshot.fields }
      const errors = Object.entries(fields).filter(([, value]) => !value).map(([field]) => ({ field, message: t("recommendationrequest.thisFieldIsRequired") }))
      if (errors.length) {
        publish({ ...snapshot, data: null, error: new ApiError(400, { code: 'VALIDATION_FAILED', message: t("recommendationrequest.enterAnItemAndPlannedReceiptDate"), messageKey: "recommendationrequest.enterAnItemAndPlannedReceiptDate", errors }) })
        return
      }
      const current = ++generation
      publish({ ...snapshot, pending: true, data: null, error: null })
      try {
        const data = await send(storeId, fields)
        if (!disposed && current === generation) publish({ ...snapshot, pending: false, data, error: null })
      } catch (error) {
        if (!disposed && current === generation) publish({ ...snapshot, pending: false, data: null, error,
          denied: ['ENTITLEMENT_REQUIRED', 'ACCESS_DENIED'].includes(error.code) ? error : snapshot.denied })
      }
    },
  }
}
