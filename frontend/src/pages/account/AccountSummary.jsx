import { Button } from '../../components/ui/Button.jsx'
import { routes } from '../../app/routes.js'

/** 전달받은 계정 정보를 표시한다. 조회와 로그인 상태 변경은 호출한 화면에서 처리한다. */
export function AccountSummary({ account, pending, onLogout }) {
  return (
    <div className="panel">
      <dl className="grid grid-cols-2 gap-3">
        <dt>이름</dt><dd>{account.displayName}</dd>
        <dt>계정 유형</dt><dd>{account.role === 'OWNER' ? '점주' : '점원'}</dd>
        <dt>이용권</dt><dd>{account.entitlementActive ? '사용 중' : '비활성'}</dd>
      </dl>
      {account.role === 'STAFF' && <a href={routes.accountPassword} className="text-[#204d35] underline">비밀번호 변경</a>}
      <Button disabled={pending} onClick={onLogout}>로그아웃</Button>
    </div>
  )
}
