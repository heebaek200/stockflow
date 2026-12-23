import { useCallback, useState } from 'react'
import { formatTurnoverMetric as metric } from '../../api/turnoverJson.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { Pager } from '../board/BoardControls.jsx'
import { lastPage } from '../board/board.js'
import { ItemGlyph } from '../items/ItemGlyph.jsx'
import { StockBadge } from '../items/ItemList.jsx'
import { formatAmount, kindLabels, unitLabels } from '../items/itemDisplay.js'
import { TurnoverPanel } from './TurnoverPanel.jsx'
import { initialTurnoverRange } from './turnoverState.js'
import { useTurnoverMetric } from './useTurnover.js'

const pageSize = 6

function PendingValues() {
  return <><td className="item-limit" colSpan={2} /><td className="turnover-wait text-muted">조회 중</td></>
}

/** 수량은 품목 유형에 맞게 구분한다. 회전율은 사용자 수식까지 반영한 서버 값을 유지한다. */
function TurnoverValues({ item, onDetail, ...query }) {
  const { state, metrics, retry, recoveryError } = useTurnoverMetric({ item, ...query })
  if (state.pending) return <PendingValues />
  if (!metrics) return <><td className="item-limit" colSpan={2} /><td className="turnover-wait text-danger">
    <StatusMessage error traceId={(state.error ?? state.data?.missing)?.traceId}>
      {state.error?.message ?? '회전율을 조회할 수 없습니다.'}
    </StatusMessage>
    {recoveryError && <StatusMessage error traceId={recoveryError.traceId}>활성 품목 목록을 다시 확인하지 못했습니다.</StatusMessage>}
    <button type="button" className="turnover-link" onClick={retry}>회전율 다시 시도</button>
  </td></>
  const amount = item.itemKind === 'INGREDIENT' ? metrics.consumptionIssues : metrics.netSales
  const rate = metrics.turnover == null ? '산출 불가' : metric(metrics.turnover) + '회'
  return <>
    <td className="item-limit">{formatAmount(amount, metrics.unit)}</td>
    <td className="item-limit">{metrics.averageClosingStock == null ? '—' : metric(metrics.averageClosingStock) + unitLabels[metrics.unit]}</td>
    <td className="turnover-value">
      <button type="button" className="turnover-link" aria-haspopup="dialog" aria-label={item.name + ' 회전율 ' + rate}
        onClick={() => onDetail(String(item.id))}><span>{rate}</span><Icon name="right" size={13} /></button>
    </td>
  </>
}

/** 이번 달의 보이는 여섯 품목만 조회하고 상세에서 다른 기간을 조회할 수 있도록 한다. */
export function TurnoverTable({ storeId, catalog, summary, onSelect, onApiError }) {
  const { items, error, reload, replaceItems, changedVersions, stockTraceIds } = catalog
  const { rows, counts } = summary
  const [kind, setKind] = useState('')
  const [page, setPage] = useState(0)
  const [detail, setDetail] = useState()
  const [notice, setNotice] = useState()
  const filtered = kind ? rows.filter(row => row.item.itemKind === kind) : rows
  const data = { totalElements: filtered.length, size: pageSize }
  const current = Math.min(page, lastPage(data))
  const range = initialTurnoverRange()
  const updateItems = useCallback((next, name, id, error) => {
    // 재조회에도 남은 품목은 행에서 수동 재시도한다. 자동 재조회를 반복하지 않는다.
    if (next.some(item => String(item.id) === id)) return
    setDetail(undefined)
    setNotice({ message: `${name} 품목의 회전율을 조회할 수 없습니다. 활성 품목 목록을 갱신했습니다.`, traceId: error?.traceId })
    replaceItems(next)
  }, [replaceItems])
  return <section className="dashboard-panel" aria-labelledby="turnover-title">
    <div className="dashboard-heading">
      <h2 id="turnover-title">품목별 재고 회전율</h2>
      <span>회전율 집계 기간 {range.fromDate} ~ {range.toDate}</span>
      <select className="field ml-auto" aria-label="회전율 품목 유형" value={kind}
        onChange={event => { setKind(event.target.value); setPage(0) }}>
        <option value="">전체 품목</option>
        {Object.entries(kindLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
      </select>
    </div>
    <FormError error={notice} />
    {error && <div className="space-y-3 p-4"><FormError error={error} />
      <Button secondary onClick={reload}>품목 다시 시도</Button></div>}
    {!items && !error && <StatusMessage kind="loading">품목 목록을 불러오는 중입니다.</StatusMessage>}
    {counts?.failed > 0 && <div className="flex flex-wrap items-center gap-2 px-4 pb-3">
      <StatusMessage warning>현재고 {counts.failed}건을 불러오지 못해 상태별 집계를 표시할 수 없습니다.</StatusMessage>
      <Button secondary onClick={reload}>재고 다시 조회</Button>
    </div>}
    {items && !filtered.length && <div className="p-4">
      <StatusMessage kind="empty">{items.length ? '선택한 유형의 품목이 없습니다.' : '등록된 품목이 없습니다.'}</StatusMessage>
    </div>}
    {filtered.length > 0 && <table className="item-table turnover-table" aria-label="품목별 재고 회전율">
      <thead><tr>
        <th scope="col">품목명</th>
        <th scope="col" className="item-limit">유형</th>
        <th scope="col">현재고</th>
        <th scope="col" className="item-limit">순판매·소비량</th>
        <th scope="col" className="item-limit">평균 재고</th>
        <th scope="col">회전율</th>
        <th scope="col">재고 상태</th>
      </tr></thead>
      <tbody>{filtered.slice(current * pageSize, (current + 1) * pageSize).map(({ item, stock, state }) => <tr key={item.id}>
        <th scope="row">
          <button type="button" onClick={() => onSelect(item.id)} aria-haspopup="dialog">
            <ItemGlyph name={item.name} /><span>{item.name}</span>
          </button>
        </th>
        <td className="item-limit">{kindLabels[item.itemKind]}</td>
        <td>{stock ? formatAmount(stock.quantity, stock.unit) : stock === null
          ? <StatusMessage error traceId={stockTraceIds?.get(String(item.id))}>조회 실패</StatusMessage> : '조회 중'}</td>
        <TurnoverValues item={item} storeId={storeId} range={range} version={changedVersions?.get(String(item.id))}
          onDetail={setDetail} onItemsRefreshed={updateItems} onApiError={onApiError} />
        <td><StockBadge state={state} /></td>
      </tr>)}</tbody>
    </table>}
    {items && <div className="item-pages">
      <span role="status">총 {formatAmount(filtered.length, '개')}</span>
      {filtered.length > pageSize && <Pager data={{ ...data, page: current }} move={setPage} />}
    </div>}
    {detail && <DetailDialog title="재고 회전율" onClose={() => setDetail(undefined)} fallbackSelector='[aria-label="회전율 품목 유형"]'>
      <TurnoverPanel storeId={storeId} initialItemId={detail} itemCatalog={{ data: items }}
        onApiError={onApiError} onItemsRefreshed={updateItems} />
    </DetailDialog>}
  </section>
}
