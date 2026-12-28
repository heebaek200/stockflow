const key = 'stockflow.recommendation-transfer'

export function saveRecommendationTransfer(recommendation) {
  const token = crypto.randomUUID()
  sessionStorage.setItem(key, JSON.stringify({ token, recommendation }))
  return token
}

export function consumeRecommendationTransfer(token) {
  if (!token) return null
  const stored = sessionStorage.getItem(key)
  if (!stored) return null

  const transfer = JSON.parse(stored)
  if (transfer?.token !== token) return null

  sessionStorage.removeItem(key)
  return transfer.recommendation
}