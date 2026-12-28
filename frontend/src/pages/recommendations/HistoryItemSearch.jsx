import { localizedDateTimeFormat } from "../../i18n/format.js"
import { t } from '../../i18n/index.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'

/** 삭제 표시와 원문 이름은 유지하고 번역 이름만 보조 표시한다. */
export function HistoryItemName({ item, option = false }) {
  return <TranslatedItemName item={{ ...item, id: item.itemId, name: item.itemName }} displayName={itemLabel(item)} option={option} />
}
import { useCallback, useEffect, useState } from 'react'
import { listHistoryItems } from '../../api/recommendationApi.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { Pagination } from '../../components/ui/Pagination.jsx'
import { usePagedList } from '../../hooks/usePagedList.js'

export const koreanTime = localizedDateTimeFormat({ timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'medium' })

/** 같은 이름으로 다시 등록한 품목과 과거 품목을 삭제 시각으로 구분한다. */
export function itemLabel({ itemName, itemDeletedAt }) {
  return itemDeletedAt ? t("historyitemsearch.deleted", { v0: itemName, v1: koreanTime.format(new Date(itemDeletedAt)) }) : itemName
}

/**
 * 선택한 품목은 검색 결과 페이지가 바뀌어도 유지한다.
 * 연속 입력이 끝나면 첫 페이지만 요청하고 이전 검색 결과의 선택을 막는다.
 */
export function HistoryItemSearch({ storeId, purpose, value, onSelect }) {
  const [input, setInput] = useState('')
  const load = useCallback(({ filters, page, size, signal }) => listHistoryItems(storeId, {
    keyword: filters, purpose, page, size,
  }, signal), [storeId, purpose])
  const { data, error, pending, retry, filters, setFilters, setPage, page } = usePagedList(load, { initialFilters: '' })
  const keyword = input.trim()
  const waiting = keyword !== filters
  useEffect(() => {
    if (!waiting) return
    const timer = setTimeout(() => setFilters(keyword), 300)
    return () => clearTimeout(timer)
  }, [keyword, waiting, setFilters])

  const trend = purpose === 'TREND'
  const rows = waiting ? [] : data?.items ?? []
  const options = value && !rows.some(row => row.itemId === value.itemId) ? [value, ...rows] : rows
  return <div className="recommendation-search">
    <TextField label={t("historyitemsearch.itemNameToSearch")} type="search" maxLength={150} value={input}
      placeholder={t("historyitemsearch.includeDeletedItems")} onChange={event => setInput(event.target.value)} />
    <label className="grid min-w-0 gap-1 text-sm font-semibold">{trend ? t("historyitemsearch.trendItem") : t("headernotifications.item")}
      <select value={value?.itemId ?? ''} disabled={!options.length}
        className="field truncate"
        onChange={event => onSelect(options.find(item => String(item.itemId) === event.target.value) ?? null)}>
        <option value="">{trend ? t("historyitemsearch.useAsRecommendationItem") : t("entryhistory.allItems")}</option>
        {options.map(item => <option key={item.itemId} value={item.itemId}><HistoryItemName item={item} option /> · {item.baseUnit}</option>)}
      </select>
    </label>
    {value?.itemDeletedAt && <p className="text-xs text-muted [overflow-wrap:anywhere]">{t("historyitemsearch.selectedItem") + " "}<HistoryItemName item={value} /> · {value.baseUnit}
    </p>}
    {waiting || pending ? <StatusMessage kind="loading">{t("stockdeductionpage.loadingItems")}</StatusMessage>
      : error ? <><FormError error={error} /><Button secondary onClick={retry}>{t("historyitemsearch.reloadItemData")}</Button></>
        : !rows.length && <StatusMessage kind="empty">{t("historyitemsearch.noItemsFound")}</StatusMessage>}
    {!waiting && <Pagination label={t("historyitemsearch.itemPage")} className="entry-pager" page={page} result={data}
      disabled={pending} onPage={setPage} previousLabel={t("historyitemsearch.previousItems")} nextLabel={t("historyitemsearch.nextItems")}
      renderPage={() => <span>{page + 1}{t("historyitemsearch.page")}</span>} />}
  </div>
}
