import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusBadge } from '../../components/ui/StatusMessage.jsx'
import { routes } from '../../app/routes.js'

/** 로그인한 역할의 정보만 표시하고 배정 점포와 이용권이 유효한 점원에게 재고 조회를 제공한다. */
export function AccountSummary({ account, pending, onLogout }) {
  const staff = account.role === 'STAFF'
  const state = account.ownerContext?.entitlementState
  const active = account.entitlementActive ?? (state === 'ACTIVE')
  const assigned = staff && active ? account.staffContext?.storeId : undefined
  const status = active ? '사용 중' : state === 'NOT_PURCHASED' ? '첫 결제 전' : state === 'INACTIVE' ? '만료' : '비활성'
  return <EntryCard heading="계정 정보" icon="user">
    <div className="account-identity">
      <span className="item-glyph">{Array.from(account.displayName ?? '')[0] || <Icon name="user" />}</span>
      <strong>{account.displayName}</strong>
      <StatusBadge>{staff ? '점원' : '점주'}</StatusBadge>
    </div>
    <dl className="account-facts">
      <div><dt>이용권</dt><dd><StatusBadge kind={active ? 'success' : 'warning'}>{status}</StatusBadge></dd></div>
      {assigned && account.staffContext.storeName && <div><dt>소속 점포</dt><dd>{account.staffContext.storeName}</dd></div>}
      {!staff && account.ownerContext?.activeStoreIds && <div><dt>운영 점포</dt><dd>{account.ownerContext.activeStoreIds.length}곳</dd></div>}
    </dl>
    <div className="account-links">
      {staff ? <>
        {assigned && <a href={routes.storeItems(assigned)}><Icon name="box" />품목·재고 조회<Icon name="right" /></a>}
        <a href={routes.accountPassword}><Icon name="lock" />비밀번호 변경<Icon name="right" /></a>
      </> : <>
        {account.ownerContext?.canChangePassword && <a href={routes.accountPassword}>
          <Icon name="lock" />비밀번호 변경<Icon name="right" />
        </a>}
        <a href={routes.stores}><Icon name="store" />점포 선택<Icon name="right" /></a>
        <a href={routes.billing}><Icon name="wallet" />결제·환불<Icon name="right" /></a>
      </>}
    </div>
    <Button secondary disabled={pending} onClick={onLogout}>{pending ? '로그아웃 중…' : '로그아웃'}</Button>
  </EntryCard>
}
