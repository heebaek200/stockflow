import { useEffect, useMemo, useState } from 'react'
import { listHistoryItems } from '../../api/recommendationApi.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { isMaxPage } from '../../utils/pagination.js'
import { useRecommendationRead } from './useRecommendationRead.js'

export const koreanTime = new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'medium' })

/** 같은 이름으로 다시 등록한 품목과 과거 품목을 삭제 시각으로 구분한다. */
export function itemLabel({ itemName, itemDeletedAt }) {
  return itemDeletedAt ? `${itemName} (삭제됨 · ${koreanTime.format(new Date(itemDeletedAt))})` : itemName
}

/**
 * 선택한 품목은 검색 결과 페이지가 바뀌어도 유지한다.
 * 연속 입력이 끝나면 첫 페이지만 요청하고 이전 검색 결과의 선택을 막는다.
 */
export function HistoryItemSearch({ storeId, purpose, value, onSelect }) {
  const [input, setInput] = useState('')
  const [search, setSearch] = useState({ keyword: '', page: 0 })
  const query = useMemo(() => ({ ...search, purpose }), [search, purpose])
  const { data, error, pending, retry } = useRecommendationRead(listHistoryItems, storeId, query)
  const keyword = input.trim()
  const waiting = keyword !== search.keyword
  useEffect(() => {
    if (!waiting) return
    const timer = setTimeout(() => setSearch({ keyword, page: 0 }), 300)
    return () => clearTimeout(timer)
  }, [keyword, waiting])

  const trend = purpose === 'TREND'
  const rows = waiting ? [] : data?.items ?? []
  const options = value && !rows.some(row => row.itemId === value.itemId) ? [value, ...rows] : rows
  const more = data && BigInt(search.page + 1) * BigInt(data.size) < BigInt(data.totalElements)
  return <div className="recommendation-search">
    <TextField label="검색할 품목명" type="search" maxLength={150} value={input}
      placeholder="삭제 품목 포함" onChange={event => setInput(event.target.value)} />
    <label className="grid min-w-0 gap-1 text-sm font-semibold">{trend ? '추세 품목' : '품목'}
      <select value={value?.itemId ?? ''} disabled={!options.length}
        className="field truncate"
        onChange={event => onSelect(options.find(item => String(item.itemId) === event.target.value) ?? null)}>
        <option value="">{trend ? '추천 품목으로 보기' : '전체 품목'}</option>
        {options.map(item => <option key={item.itemId} value={item.itemId}>{itemLabel(item)} · {item.baseUnit}</option>)}
      </select>
    </label>
    {value?.itemDeletedAt && <p className="text-xs text-muted [overflow-wrap:anywhere]">
      선택한 품목 · {itemLabel(value)} · {value.baseUnit}
    </p>}
    {waiting || pending ? <StatusMessage kind="loading">품목을 불러오는 중입니다.</StatusMessage>
      : error ? <><FormError error={error} /><Button secondary onClick={retry}>품목 다시 불러오기</Button></>
        : !rows.length && <StatusMessage kind="empty">검색한 품목이 없습니다.</StatusMessage>}
    {!waiting && (search.page > 0 || more) && <nav aria-label="품목 페이지" className="entry-pager">
      <Button secondary disabled={!search.page || pending} onClick={() => setSearch({ keyword, page: search.page - 1 })}>이전 품목</Button>
      <span>{search.page + 1}쪽</span>
      <Button secondary disabled={!more || isMaxPage(search.page)} onClick={() => setSearch({ keyword, page: search.page + 1 })}>다음 품목</Button>
    </nav>}
  </div>
}
