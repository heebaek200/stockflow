const key = 'stockflow.recommendation-transfer'

/** 품목과 수량이 주소에 노출되지 않도록 현재 탭에 추천 정보를 저장하고 이동용 토큰만 반환한다. */
export function saveRecommendationTransfer(recommendation) {
  const token = crypto.randomUUID()
  sessionStorage.setItem(key, JSON.stringify({ token, recommendation }))
  return token
}

/**
 * 토큰이 일치하는 추천 정보만 한 번 반환한다.
 * 새로고침이나 이전 주소 재사용으로 초안이 다시 채워지지 않도록 반환 전에 저장소에서 제거한다.
 */
export function consumeRecommendationTransfer(token) {
  if (!token) return null
  const stored = sessionStorage.getItem(key)
  if (!stored) return null

  const transfer = JSON.parse(stored)
  if (transfer?.token !== token) return null

  sessionStorage.removeItem(key)
  return transfer.recommendation
}