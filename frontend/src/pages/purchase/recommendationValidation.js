import { getCurrentAccount } from '../../api/accountApi.js'
import { getItem } from '../../api/inventoryApi.js'
import { canTransferRecommendation, recommendationTransferError } from './purchaseForm.js'

export async function validateRecommendationTransfer(recommendation, storeId, signal) {
  if (!canTransferRecommendation(recommendation)) {
    return '발주에 사용할 수 없는 추천 결과입니다.'
  }

  try {
    const [account, item] = await Promise.all([
      getCurrentAccount({ signal }),
      getItem(storeId, recommendation.itemId, { signal }),
    ])
    return recommendationTransferError(recommendation, storeId, account, item)
  } catch (error) {
    if (signal?.aborted) throw error
    if (error.code === 'RESOURCE_NOT_FOUND') {
      return '점포 또는 추천 품목을 더 이상 사용할 수 없습니다.'
    }
    if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(error.code)) {
      return '발주 등록 권한이 없습니다.'
    }
    return '추천 정보를 확인하지 못했습니다. 다시 시도해 주세요.'
  }
}