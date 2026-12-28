import { t } from '../../i18n/index.js'
import { Button } from '../../components/ui/Button.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { EntryHistory, EntryPager } from '../inventory/EntryHistory.jsx'
import { ItemGlyph } from '../items/ItemGlyph.jsx'
import { formatAmount } from '../items/itemDisplay.js'
import { formatSupplierContact } from './supplierContact.js'

/** 여러 행을 한 발주로 묶어 품목별 수량과 발주 당시 저장 단위를 나란히 표시한다. */
function OrderLines({ items }) {
  return <ul className="order-lines">
    {items.map(line => <li key={line.itemId}>
      <span className="flex min-w-0 items-center gap-1.5"><ItemGlyph name={line.itemName} />{line.itemName}</span>
      <strong>{formatAmount(line.quantity, line.baseUnit ?? " " + t("purchaseforms.unitUnknownContext557"))}</strong>
    </li>)}
  </ul>
}

/** 발주일은 한국 업무일 원문을 유지하고 이력 필터와 페이지 이동은 재고 화면과 공유한다. */
export function OrderHistory({ list, items, onSearch, selected, onSelect, locked }) {
  return <EntryHistory title={t("layoutnavigation.purchaseOrders")} listing={list} page={list.page} items={items} columns={[t("issuehistory.quantity"), t("layoutnavigation.supplier")]}
    onSearch={onSearch} onPage={list.setPage} onRetry={list.retry} empty={t("purchasehistory.noOrderRecordsMatchTheCriteria")}
    itemLabel={t("purchasehistory.itemFilter")} retryLabel={t("boardcontrols.reload")}>
    {list.result?.items.map(order => <tr key={order.id} className="order-record">
      <th scope="row" colSpan={2}>
        <OrderLines items={order.items} />
        <time dateTime={order.orderedOn}>{order.orderedOn}</time>
      </th>
      <td className="order-supplier">{order.supplierName}</td>
      <td><button type="button" className="entry-open" disabled={locked} aria-haspopup="dialog"
        aria-pressed={String(order.id) === selected} onClick={() => onSelect(order.id)}
        aria-label={t("purchasehistory.viewOrderDetails", { v0: order.orderedOn, v1: order.supplierName })}><Icon name="right" size={16} /></button></td>
    </tr>)}
  </EntryHistory>
}

/** 같은 이름의 거래처는 연락처로 구분하고 조회 전용인 경우 수정 동작을 숨긴다. */
export function SupplierList({ list, onSelect, canEdit, locked }) {
  const { result, pending, error } = list
  return <section className="entry-card" aria-labelledby="suppliers-title">
    <div className="entry-heading">
      <h2 id="suppliers-title">{t("purchasehistory.supplierList")}</h2>
      {result && <span className="text-xs font-medium text-muted">{t("billingpanels.total") + " "}{formatAmount(result.totalElements, t("headernotifications.items"))}</span>}
    </div>
    {pending && <div className="entry-fields"><StatusMessage kind="loading">{t("purchasehistory.loadingList")}</StatusMessage></div>}
    {error && <div className="entry-fields"><FormError error={error} />
      <Button secondary onClick={list.retry}>{t("boardcontrols.reload")}</Button></div>}
    {result && (!result.items.length
      ? <div className="entry-fields"><StatusMessage kind="empty">{t("purchasehistory.noActiveSuppliersRegistered")}</StatusMessage></div>
      : <ul className="supplier-list">{result.items.map(supplier => {
        const contact = formatSupplierContact(supplier.contact ?? '') || t("purchasehistory.contactDetailsNotRegistered")
        return <li key={supplier.id}>
          <button type="button" className="supplier-info" disabled={locked} onClick={() => onSelect(supplier.id)} aria-haspopup="dialog">
            <span className="item-glyph"><Icon name="truck" /></span>
            <span className="min-w-0"><strong>{supplier.name}</strong><small>{contact}</small></span>
            {!canEdit && <Icon name="right" size={16} />}
          </button>
          {canEdit && <button type="button" className="entry-open" aria-label={supplier.name + ' · ' + contact + " " + t("comments.edit")}
            disabled={locked} aria-haspopup="dialog" onClick={() => onSelect(supplier.id, 'edit')}><Icon name="edit" size={16} /></button>}
        </li>
      })}</ul>)}
    {result && <EntryPager label={t("purchasehistory.supplierListPage")} page={list.page} result={result} pending={locked || pending}
      onPage={list.setPage} always />}
  </section>
}

/** 원본 기록을 확인한 뒤 권한에 따라 수정 또는 삭제를 선택한다. */
export function PurchaseDetail({ value, orders, label, canEdit, locked, onEdit, deleteAction }) {
  return <div className="entry-detail [overflow-wrap:anywhere]">
    <dl className="entry-facts">
      <div><dt>{orders ? t("layoutnavigation.supplier") : t("purchaseforms.name")}</dt><dd>{orders ? value.supplierName : value.name}</dd></div>
      <div><dt>{orders ? t("purchaseforms.orderDate") : t("purchaseforms.contactDetails")}</dt><dd>{orders ? value.orderedOn : formatSupplierContact(value.contact ?? '') || t("purchasehistory.notRegistered")}</dd></div>
    </dl>
    {orders && <OrderLines items={value.items} />}
    {canEdit && <div className="purchase-actions">
      {deleteAction}
      <Button disabled={locked} onClick={onEdit}><Icon name="edit" size={16} />{label}{" " + t("comments.edit")}</Button>
    </div>}
  </div>
}
