import { AccessErrorPage } from './AccessErrorPage.jsx'
import { ReceiptsPage } from './receipts/ReceiptsPage.jsx'

/** 공통 앱이 권한을 확인한 경로에서 실입고 화면을 연결하고, 나머지는 404를 표시한다. */
export function NotFoundPage({ account, storeId, onApiError }) {
  if (storeId && location.pathname === `/stores/${storeId}/receipts`) {
    // 점포가 바뀌면 이전 점포의 입력과 미확정 요청 상태를 다시 사용하지 않는다.
    return <ReceiptsPage key={storeId} account={account} storeId={storeId} onApiError={onApiError} />
  }

  return <AccessErrorPage error={{ code: 'RESOURCE_NOT_FOUND' }} account={account} />
}
