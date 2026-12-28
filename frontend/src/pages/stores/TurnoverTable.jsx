import { t } from '../../i18n/index.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'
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
  return <><td className="item-limit" colSpan={2} /><td className="turnover-wait text-muted">{t("entrylayout.loading")}</td></>
}

/** 수량은 품목 유형에 맞게 구분한다. 회전율은 사용자 수식까지 반영한 서버 값을 유지한다. */
function TurnoverValues({ item, onDetail, ...query }) {
  const { state, metrics, retry, recoveryError } = useTurnoverMetric({ item, ...query })
  if (state.pending) return <PendingValues />
  if (!metrics) return <><td className="item-limit" colSpan={2} /><td className="turnover-wait text-danger">
    <span role="alert">{recoveryError ? t("turnoverpanel.unableToRecheckActiveItems") : state.error?.message ?? t("turnovertable.turnoverLookupFailed")}</span>
    <button type="button" className="turnover-link" onClick={retry}>{t("turnoverpanel.retryTurnover")}</button>
  </td></>
  const amount = item.itemKind === 'INGREDIENT' ? metrics.consumptionIssues : metrics.netSales
  const rate = metrics.turnover == null ? t("recommendationresult.unavailableCalculation") : metric(metrics.turnover) + t("recommendationresult.times")
  return <>
    <td className="item-limit">{formatAmount(amount, metrics.unit)}</td>
    <td className="item-limit">{metrics.averageClosingStock == null ? '—' : metric(metrics.averageClosingStock) + unitLabels[metrics.unit]}</td>
    <td className="turnover-value">
      <button type="button" className="turnover-link" aria-haspopup="dialog" aria-label={item.name + " " + t("storesettingspage.turnover") + " " + rate}
        onClick={() => onDetail(String(item.id))}><span>{rate}</span><Icon name="right" size={13} /></button>
    </td>
  </>
}

/** 이번 달의 보이는 여섯 품목만 조회하고 상세에서 다른 기간을 조회할 수 있도록 한다. */
export function TurnoverTable({ storeId, catalog, summary, onSelect, onApiError }) {
  const { items, error, reload, replaceItems, changedVersions } = catalog
  const { rows, counts } = summary
  const [kind, setKind] = useState('')
  const [page, setPage] = useState(0)
  const [detail, setDetail] = useState()
  const [notice, setNotice] = useState('')
  const filtered = kind ? rows.filter(row => row.item.itemKind === kind) : rows
  const data = { totalElements: filtered.length, size: pageSize }
  const current = Math.min(page, lastPage(data))
  const range = initialTurnoverRange()
  const updateItems = useCallback((next, name, id) => {
    // 재조회에도 남은 품목은 행에서 수동 재시도한다. 자동 재조회를 반복하지 않는다.
    if (next.some(item => String(item.id) === id)) return
    setDetail(undefined)
    setNotice(t("turnoverpanel.unableToLoadTurnoverForTheActiveItemList", { v0: name }))
    replaceItems(next)
  }, [replaceItems])
  return <section className="dashboard-panel" aria-labelledby="turnover-title">
    <div className="dashboard-heading">
      <h2 id="turnover-title">{t("turnovertable.stockTurnoverByItem")}</h2>
      <span>{Number(range.toDate.slice(5, 7))}{t("turnovertable.monthDay1") + " "}{Number(range.toDate.slice(-2))}{t("paymentsmoketest.days")}</span>
      <select data-turnover-kind className="field ml-auto" aria-label={t("turnovertable.turnoverItemType")} value={kind}
        onChange={event => { setKind(event.target.value); setPage(0) }}>
        <option value="">{t("entryhistory.allItems")}</option>
        {Object.entries(kindLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
      </select>
    </div>
    {notice && <StatusMessage>{notice}</StatusMessage>}
    {error && <div className="space-y-3 p-4"><FormError error={error} />
      <Button secondary onClick={reload}>{t("turnoverpanel.retryItems")}</Button></div>}
    {!items && !error && <StatusMessage kind="loading">{t("itemlist.loadingItemList")}</StatusMessage>}
    {counts?.failed > 0 && <div className="flex flex-wrap items-center gap-2 px-4 pb-3">
      <StatusMessage warning>{t("adjustmentform.currentStock") + " "}{counts.failed}{t("turnovertable.recordsCouldNotBeLoadedStatusCountsAreUnavailable")}</StatusMessage>
      <Button secondary onClick={reload}>{t("turnovertable.reloadStock")}</Button>
    </div>}
    {items && !filtered.length && <div className="p-4">
      <StatusMessage kind="empty">{items.length ? t("turnovertable.noItemsOfTheSelectedType") : t("recommendationspage.noItemsRegistered")}</StatusMessage>
    </div>}
    {filtered.length > 0 && <table className="item-table turnover-table" aria-label={t("turnovertable.stockTurnoverByItem")}>
      <thead><tr>
        <th scope="col">{t("entryhistory.itemName")}</th>
        <th scope="col" className="item-limit">{t("itemlist.type")}</th>
        <th scope="col">{t("adjustmentform.currentStock")}</th>
        <th scope="col" className="item-limit">{t("turnovertable.netSalesAndConsumption")}</th>
        <th scope="col" className="item-limit">{t("turnovertable.averageStock")}</th>
        <th scope="col">{t("storesettingspage.turnover")}</th>
        <th scope="col">{t("itemlist.stockStatus")}</th>
      </tr></thead>
      <tbody>{filtered.slice(current * pageSize, (current + 1) * pageSize).map(({ item, stock, state }) => <tr key={item.id}>
        <th scope="row">
          <button type="button" onClick={() => onSelect(item.id)} aria-haspopup="dialog">
            <ItemGlyph name={item.name} /><span><TranslatedItemName item={item} /></span>
          </button>
        </th>
        <td className="item-limit">{kindLabels[item.itemKind]}</td>
        <td>{stock ? formatAmount(stock.quantity, stock.unit) : stock === null ? t("entrylayout.loadFailed") : t("entrylayout.loading")}</td>
        <TurnoverValues item={item} storeId={storeId} range={range} version={changedVersions?.get(String(item.id))}
          onDetail={setDetail} onItemsRefreshed={updateItems} onApiError={onApiError} />
        <td><StockBadge state={state} /></td>
      </tr>)}</tbody>
    </table>}
    {items && <div className="item-pages">
      <span role="status">{t("billingpanels.total") + " "}{formatAmount(filtered.length, t("comments.units"))}</span>
      {filtered.length > pageSize && <Pager data={{ ...data, page: current }} move={setPage} />}
    </div>}
    {detail && <DetailDialog title={t("turnoverpanel.stockTurnover")} onClose={() => setDetail(undefined)} fallbackSelector='[data-turnover-kind]'>
      <TurnoverPanel storeId={storeId} initialItemId={detail} itemCatalog={{ data: items }}
        onApiError={onApiError} onItemsRefreshed={updateItems} />
    </DetailDialog>}
  </section>
}
