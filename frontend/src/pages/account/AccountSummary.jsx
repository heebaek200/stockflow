import { t } from '../../i18n/index.js'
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
  const status = active ? t("accountsummary.active") : state === 'NOT_PURCHASED' ? t("accountsummary.beforeFirstPayment") : state === 'INACTIVE' ? t("accountsummary.expired") : t("accountsummary.inactive")
  return <EntryCard heading={t("accountsummary.accountInformation")} icon="user">
    <div className="account-identity">
      <span className="item-glyph">{Array.from(account.displayName ?? '')[0] || <Icon name="user" />}</span>
      <strong>{account.displayName}</strong>
      <StatusBadge>{staff ? t("appheader.staff") : t("appheader.owner")}</StatusBadge>
    </div>
    <dl className="account-facts">
      <div><dt>{t("accountsummary.subscription")}</dt><dd><StatusBadge kind={active ? 'success' : 'warning'}>{status}</StatusBadge></dd></div>
      {assigned && account.staffContext.storeName && <div><dt>{t("accountsummary.assignedStore")}</dt><dd>{account.staffContext.storeName}</dd></div>}
      {!staff && account.ownerContext?.activeStoreIds && <div><dt>{t("accountsummary.managedStores")}</dt><dd>{account.ownerContext.activeStoreIds.length}{t("accountsummary.stores")}</dd></div>}
    </dl>
    <div className="account-links">
      {staff ? <>
        {assigned && <a href={routes.storeItems(assigned)}><Icon name="box" />{t("accountsummary.viewItemsAndStock")}<Icon name="right" /></a>}
        <a href={routes.accountPassword}><Icon name="lock" />{t("accountsummary.changePassword")}<Icon name="right" /></a>
      </> : <>
        <a href={routes.stores}><Icon name="store" />{t("layoutnavigation.selectStore")}<Icon name="right" /></a>
        <a href={routes.billing}><Icon name="wallet" />{t("layoutnavigation.paymentsAndRefunds")}<Icon name="right" /></a>
      </>}
    </div>
    <Button secondary disabled={pending} onClick={onLogout}>{pending ? t("accountsummary.signingOut") : t("accountsummary.signOut")}</Button>
  </EntryCard>
}
