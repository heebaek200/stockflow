import { useCallback, useEffect, useMemo, useState, useSyncExternalStore } from 'react'
import { getDashboard } from '../../api/dashboardApi.js'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { createDashboardRequest, recentMonths } from './dashboardState.js'
import { DashboardMetrics } from './DashboardMetrics.jsx'
import { TurnoverPanel } from './TurnoverPanel.jsx'

/** 공통 인증·점포 권한 확인 이후 선택 점포의 월별 통계를 표시한다. */
export function StoreDashboardPage({ account, storeId, store, onApiError }) {
  const [fields, setFields] = useState(recentMonths)
  const [range, setRange] = useState({})
  const [validation, setValidation] = useState('')
  const [retry, setRetry] = useState(0)
  const [turnoverError, setTurnoverError] = useState(null)
  const reportTurnoverError = useCallback(error => {
    setTurnoverError(error)
    onApiError?.(error)
  }, [onApiError])
  // 점포나 조회 조건이 바뀐 렌더부터 이전 지표를 숨긴다.
  const request = useMemo(() => createDashboardRequest((id, filters, signal) => getDashboard(id, { ...filters, signal })), [storeId, range])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  useEffect(() => {
    void request.load(storeId, range)
    return request.cancel
  }, [request, storeId, range, retry])
  const denied = ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(state.error?.code)
  useEffect(() => { if (denied) onApiError?.(state.error) }, [denied, state.error, onApiError])

  function submit(event) {
    event.preventDefault()
    if (!fields.fromMonth || !fields.toMonth || fields.fromMonth > fields.toMonth) {
      setValidation('시작 월과 종료 월을 함께 입력하고, 시작 월을 종료 월 이전으로 지정해 주세요.')
      return
    }
    setValidation('')
    setRange({ ...fields })
  }

  if (denied || turnoverError) return <AccessErrorPage error={turnoverError ?? state.error} account={account} />
  return <section className="space-y-5">
    <div><h1 className="page-title">{store?.name ?? '점포'} 대시보드</h1>
      <p className="mt-2 text-sm text-[#5d6f62]">월별 매출과 품목별 순판매량을 확인합니다.</p></div>
    <section className="panel min-w-0 grid-cols-1 space-y-4" aria-labelledby="monthly-title">
      <h2 id="monthly-title" className="text-lg font-bold">월별 운영</h2>
      <form onSubmit={submit} className="grid gap-3 sm:grid-cols-2">
        {['fromMonth', 'toMonth'].map((name, index) => <label key={name} className="grid min-w-0 gap-1 text-sm font-semibold">
          {index === 0 ? '시작 월' : '종료 월'}<input type="month" required value={fields[name]}
            className="min-w-0 rounded-lg border border-[#c9d6cb] px-3 py-2"
            aria-invalid={Boolean(state.error?.fields?.[name])}
            onChange={event => setFields(current => ({ ...current, [name]: event.target.value }))} />
          {state.error?.fields?.[name] && <span className="text-sm text-red-700">{state.error.fields[name]}</span>}</label>)}
        <div className="flex flex-wrap gap-2 sm:col-span-2"><Button type="submit">조회</Button>
          <Button secondary onClick={() => { setFields(recentMonths()); setRange({}); setValidation('') }}>최근 6개월</Button></div>
      </form>
      {validation && <StatusMessage error>{validation}</StatusMessage>}
      <p className="text-sm text-[#5d6f62]">조회 기간: {range.fromMonth ? `${range.fromMonth} ~ ${range.toMonth}` : '이번 달 포함 최근 6개월'} · 월 오름차순</p>
      {state.pending && <StatusMessage>월별 통계를 불러오는 중입니다.</StatusMessage>}
      {!state.pending && state.error && <div className="space-y-3"><FormError error={state.error} />
        <Button secondary onClick={() => setRetry(value => value + 1)}>다시 시도</Button></div>}
      {state.data && <DashboardMetrics months={state.data.months} />}
    </section>
    <TurnoverPanel storeId={storeId} account={account} onApiError={reportTurnoverError} />
    {account?.role === 'OWNER' && <section className="panel space-y-3" aria-label="소비 마감 연결 영역"><h2 className="text-lg font-bold">일별 소비 입력 마감 · 점주</h2>
      <p className="text-sm text-[#5d6f62]">업무일별 마감 상태와 마감·해제 기능이 연결될 영역입니다.</p></section>}
  </section>
}
