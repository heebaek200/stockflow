import { AccessErrorPage } from './AccessErrorPage.jsx'

/** 정의되지 않은 클라이언트 경로를 공통 404 안내로 표시한다. */
export function NotFoundPage({ account }) {
  return <AccessErrorPage error={{ code: 'RESOURCE_NOT_FOUND' }} account={account} />
}
