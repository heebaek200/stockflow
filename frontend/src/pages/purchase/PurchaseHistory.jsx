import { useState } from 'react'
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
      <strong>{formatAmount(line.quantity, line.baseUnit ?? ' · 단위 확인 불가')}</strong>
    </li>)}
  </ul>
}

/** 적용된 조회 품목으로 목록의 표시 행만 좁히고 발주별 원본과 페이지는 유지한다. */
export function OrderHistory({ list, items, onSearch, selected, onSelect, locked }) {
  const [onlyMatched, setOnlyMatched] = useState(false)
  const itemId = list.filters?.itemId
  function search(filters) {
    if (!filters.itemId) setOnlyMatched(false)
    onSearch(filters)
  }
  return <EntryHistory title="발주" listing={list} page={list.page} items={items} columns={['수량', '거래처']}
    onSearch={search} onPage={list.setPage} onRetry={list.retry} empty="조건에 맞는 발주 기록이 없습니다."
    subtitle={<label className="inline-flex items-center gap-2">
      <input type="checkbox" disabled={!itemId} checked={onlyMatched} onChange={event => setOnlyMatched(event.target.checked)} />
      검색한 품목만 표시
    </label>}
    itemLabel="조회 품목" retryLabel="다시 조회">
    {list.result?.items.map(order => <tr key={order.id} className="order-record">
      <th scope="row" colSpan={2}>
        <OrderLines items={onlyMatched ? order.items.filter(line => String(line.itemId) === String(itemId)) : order.items} />
        <time dateTime={order.orderedOn}>{order.orderedOn}</time>
      </th>
      <td className="order-supplier">{order.supplierName}</td>
      <td><button type="button" className="entry-open" disabled={locked} aria-haspopup="dialog"
        aria-pressed={String(order.id) === selected} onClick={() => onSelect(order.id)}
        aria-label={`${order.orderedOn} ${order.supplierName} 발주 상세 보기`}><Icon name="right" size={16} /></button></td>
    </tr>)}
  </EntryHistory>
}

/** 같은 이름의 거래처는 연락처로 구분하고 조회 전용인 경우 수정 동작을 숨긴다. */
export function SupplierList({ list, onSelect, canEdit, locked }) {
  const { result, pending, error } = list
  return <section className="entry-card" aria-labelledby="suppliers-title">
    <div className="entry-heading">
      <h2 id="suppliers-title">거래처 목록</h2>
      {result && <span className="text-xs font-medium text-muted">총 {formatAmount(result.totalElements, '건')}</span>}
    </div>
    {pending && <div className="entry-fields"><StatusMessage kind="loading">목록을 불러오는 중입니다.</StatusMessage></div>}
    {error && <div className="entry-fields"><FormError error={error} />
      <Button secondary onClick={list.retry}>다시 조회</Button></div>}
    {result && (!result.items.length
      ? <div className="entry-fields"><StatusMessage kind="empty">등록된 활성 거래처가 없습니다.</StatusMessage></div>
      : <ul className="supplier-list">{result.items.map(supplier => {
        const contact = formatSupplierContact(supplier.contact ?? '') || '연락처 미등록'
        return <li key={supplier.id}>
          <button type="button" className="supplier-info" disabled={locked} onClick={() => onSelect(supplier.id)} aria-haspopup="dialog">
            <span className="item-glyph"><Icon name="truck" /></span>
            <span className="min-w-0"><strong>{supplier.name}</strong><small>{contact}</small></span>
            {!canEdit && <Icon name="right" size={16} />}
          </button>
          {canEdit && <button type="button" className="entry-open" aria-label={supplier.name + ' · ' + contact + ' 수정'}
            disabled={locked} aria-haspopup="dialog" onClick={() => onSelect(supplier.id, 'edit')}><Icon name="edit" size={16} /></button>}
        </li>
      })}</ul>)}
    {result && <EntryPager label="거래처 목록 페이지" page={list.page} result={result} pending={locked || pending}
      onPage={list.setPage} always />}
  </section>
}

/** 원본 기록을 확인한 뒤 권한에 따라 수정 또는 삭제를 선택한다. */
export function PurchaseDetail({ value, orders, label, canEdit, locked, onEdit, deleteAction }) {
  return <div className="entry-detail [overflow-wrap:anywhere]">
    <dl className="entry-facts">
      <div><dt>{orders ? '거래처' : '이름'}</dt><dd>{orders ? value.supplierName : value.name}</dd></div>
      <div><dt>{orders ? '발주일' : '연락처'}</dt><dd>{orders ? value.orderedOn : formatSupplierContact(value.contact ?? '') || '미등록'}</dd></div>
    </dl>
    {orders && <OrderLines items={value.items} />}
    {canEdit && <div className="purchase-actions">
      {deleteAction}
      <Button disabled={locked} onClick={onEdit}><Icon name="edit" size={16} />{label} 수정</Button>
    </div>}
  </div>
}
