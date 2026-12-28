import { getCurrentAccount } from '../../api/accountApi.js'
import { getItem } from '../../api/inventoryApi.js'
import { canChangePurchase, canTransferRecommendation, recommendationTransferError } from './purchaseForm.js'

/**
 * 추천 산출 후 권한과 품목 상태가 바뀔 수 있어 화면 진입 시와 저장 직전에 다시 조회한다.
 * 입력을 유지하며 재시도할 오류와 추가 저장을 막을 권한 거절을 구분한다.
 */
export async function validateRecommendationTransfer(recommendation, storeId, signal) {
  if (!canTransferRecommendation(recommendation)) {
    return { error: '발주에 사용할 수 없는 추천 결과입니다.' }
  }

  try {
    const [account, item] = await Promise.all([
      getCurrentAccount({ signal }),
      getItem(storeId, recommendation.itemId, { signal }),
    ])
    if (!canChangePurchase(account)) {
      return { denied: account?.role === 'OWNER' ? { code: 'ENTITLEMENT_REQUIRED', account } : { code: 'ACCESS_DENIED' } }
    }
    return { error: recommendationTransferError(recommendation, storeId, account, item) }
  } catch (error) {
    if (signal?.aborted) throw error
    if (error.code === 'RESOURCE_NOT_FOUND') {
      return { error: '점포 또는 추천 품목을 더 이상 사용할 수 없습니다.' }
    }
    if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(error.code)) {
      return { denied: error }
    }
    return { error: '추천 정보를 확인하지 못했습니다. 다시 시도해 주세요.' }
  }
}