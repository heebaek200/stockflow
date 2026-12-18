import { useMemo, useState } from 'react'
import { listItems } from '../../api/inventoryApi.js'
import { loadChoices } from '../../api/purchaseApi.js'
import { getRecommendation, listRecommendations } from '../../api/recommendationApi.js'
import { formatTurnoverMetric as format } from '../../api/turnoverJson.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { isMaxPage } from '../../utils/pagination.js'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { RecommendationResult, sources } from './RecommendationResult.jsx'
import { useRecommendationRead } from './useRecommendationRead.js'

const initialFilters = { itemId: '', fromDate: '', toDate: '', page: 0 }
const koreanTime = new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'medium' })

/** 활성 품목은 이름과 검색 선택지에만 사용하고 과거 단위는 이력에서 읽는다. */
function loadCatalog(storeId, _, signal) {
  return loadChoices(query => listItems(storeId, query), { signal })
}

/** 이용권이 만료된 점주도 자신의 점포 이력을 열람할 수 있다. */
export function RecommendationHistoryPage({ account, storeId }) {
  if (account?.role !== 'OWNER') return <AccessErrorPage error={{ code: 'ACCESS_DENIED' }} account={account} />
  return <History key={`${account.accountId}:${storeId}`} storeId={storeId} />
}

/** 필터 변경 시 첫 페이지로 돌아가고 페이지 이동 시 검색 조건을 보존한다. */
function History({ storeId }) {
  const [filters, setFilters] = useState(initialFilters)
  const catalog = useRecommendationRead(loadCatalog, storeId)
  const names = useMemo(() => new Map(catalog.data?.map(item => [String(item.id), item.name])), [catalog.data])
  const invalid = filters.fromDate && filters.toDate && filters.fromDate > filters.toDate
  function change(event) {
    setFilters({ ...filters, [event.target.name]: event.target.value, page: 0 })
  }
  return <section className="min-w-0 space-y-5">
    <div className="flex flex-wrap items-center justify-between gap-2">
      <h1 className="page-title">추천 이력</h1>
      <a className="text-sm font-semibold underline" href={`/stores/${storeId}/recommendations`}>발주 추천으로 돌아가기</a>
    </div>
    <section aria-label="추천 이력 검색" className="panel space-y-3">
      <div className="grid gap-3 md:grid-cols-3">
        <label className="grid min-w-0 gap-1 text-sm font-semibold">품목
          <select name="itemId" value={filters.itemId} onChange={change} disabled={!catalog.data?.length}
            className="w-full min-w-0 rounded-lg border border-[#c9d6cb] bg-white p-2.5">
            <option value="">전체 품목</option>
            {catalog.data?.map(item => <option key={item.id} value={item.id}>{item.name} · {item.baseUnit}</option>)}
          </select>
        </label>
        <TextField label="산정 시작일 (한국)" type="date" name="fromDate" value={filters.fromDate} onChange={change} />
        <TextField label="산정 종료일 (한국)" type="date" name="toDate" value={filters.toDate} onChange={change}
          error={invalid ? '종료일은 시작일보다 빠를 수 없습니다.' : undefined} />
      </div>
      <Button secondary onClick={() => setFilters(initialFilters)}>검색 조건 초기화</Button>
      {catalog.pending && <StatusMessage>품목을 불러오는 중입니다.</StatusMessage>}
      {catalog.error && <><FormError error={catalog.error} /><Button secondary onClick={catalog.retry}>품목 다시 불러오기</Button></>}
    </section>
    {!invalid && <HistoryList storeId={storeId} filters={filters} names={names} catalogReady={Boolean(catalog.data)}
      move={page => setFilters({ ...filters, page })} />}
  </section>
}

/** 목록 조회가 바뀌면 펼쳐 둔 상세 요청도 함께 종료한다. */
function HistoryList({ storeId, filters, names, catalogReady, move }) {
  const { data, pending, error, retry } = useRecommendationRead(listRecommendations, storeId, filters)
  if (pending) return <StatusMessage>추천 이력을 불러오는 중입니다.</StatusMessage>
  if (error) return <ReadError error={error} retry={retry} />
  const { page } = filters
  const pages = (BigInt(data.totalElements) + BigInt(data.size) - 1n) / BigInt(data.size)
  const more = BigInt(page + 1) < pages
  return <section aria-label="추천 이력 목록" className="space-y-3">
    <p className="text-sm">총 {format(data.totalElements)}건 · 산정 시각은 한국 시간입니다. 수량과 단위는 산정 당시 기준입니다.</p>
    {!data.items.length && <StatusMessage>조회 조건에 해당하는 추천 이력이 없습니다.</StatusMessage>}
    {data.items.map(row => <HistoryEntry key={row.id} storeId={storeId} row={row}
      name={names.get(row.itemId) ?? (catalogReady ? '비활성 품목' : '품목명 확인 전')} />)}
    {(page > 0 || more) && <nav aria-label="추천 이력 페이지" className="flex flex-wrap items-center justify-center gap-3">
      <Button secondary disabled={!page} onClick={() => move(page - 1)}>이전</Button>
      <span>{page + 1} / {format(pages)} 페이지</span>
      <Button secondary disabled={!more || isMaxPage(page)} onClick={() => move(page + 1)}>다음</Button>
    </nav>}
    {more && isMaxPage(page) && <StatusMessage>조회 가능한 페이지를 초과했습니다. 검색 기간을 좁혀 주세요.</StatusMessage>}
  </section>
}

/** 선택한 행 바로 아래에서 과거 결과를 열고 목록 위치를 유지한다. */
function HistoryEntry({ storeId, row, name }) {
  const [open, setOpen] = useState(false)
  return <article className="min-w-0 space-y-3">
    <div className="panel grid min-w-0 items-center gap-3 sm:grid-cols-[1fr_auto_auto]">
      <div className="min-w-0">
        <h2 className="break-all font-bold">{name}</h2>
        <p className="text-sm text-[#5d6f62]"><time dateTime={row.calculatedAt}>{koreanTime.format(new Date(row.calculatedAt))}</time> 산정</p>
        <p className="text-sm">{row.targetMonth} 대상 · 예정 입고일 {row.expectedReceiptOn}</p>
      </div>
      <div className="min-w-0 sm:text-right">
        <p className="break-all text-lg font-bold text-[#204d35]">{row.recommendedQuantity === null ? '—' : `${format(row.recommendedQuantity)} ${row.unit}`}</p>
        <p className="text-sm">{sources[row.sourceType] ?? row.sourceType}</p>
        {row.recommendedQuantity === null && <p>{row.explanation}</p>}
      </div>
      {row.id && <Button secondary aria-expanded={open} onClick={() => setOpen(!open)}>{open ? '상세 닫기' : '상세 보기'}</Button>}
    </div>
    {open && <HistoryDetail storeId={storeId} id={row.id} name={name} />}
  </article>
}

/** 저장된 상세 응답만 렌더링하여 현재 설정이나 최근 추천으로 덮어쓰지 않는다. */
function HistoryDetail({ storeId, id, name }) {
  const { data, pending, error, retry } = useRecommendationRead(getRecommendation, storeId, id)
  if (pending) return <StatusMessage>산정 당시의 계산 근거를 불러오는 중입니다.</StatusMessage>
  if (error) return <ReadError error={error} retry={retry} />
  return <RecommendationResult result={data} itemName={name} />
}

/** 실패한 조회만 재시도하며 다른 점포의 이력은 노출하지 않는다. */
function ReadError({ error, retry }) {
  return <div className="space-y-2">
    <FormError error={error} />
    {Object.values(error.fields ?? {}).map(message => <p key={message}>{message}</p>)}
    {[403, 404].includes(error.status) ? <p>현재 점포에서 해당 추천 이력을 확인할 수 없습니다.</p>
      : <Button secondary onClick={retry}>다시 조회</Button>}
  </div>
}
