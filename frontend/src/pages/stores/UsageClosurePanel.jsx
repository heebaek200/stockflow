import { useState } from 'react'
import { getUsageClosure, saveUsageClosure } from '../../api/recommendationSettingsApi.js'
import { Button } from '../../components/ui/Button.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { koreaBusinessDate, canEditOperations } from './recommendationSettingsState.js'
import { useSettingsResource, useSettingsWriteControl } from './useSettingsResource.js'
import { ResourceStatus } from './RecommendationSettingsPanel.jsx'

/** 점원에게 조회·변경 요청을 보내지 않는 점주 전용 마감 영역이다. */
export function UsageClosurePanel(props) {
  if (props.account?.role !== 'OWNER') return null
  return <UsageClosure key={props.storeId} {...props} />
}
function UsageClosure({ account, storeId, store }) {
  const [date, setDate] = useState(koreaBusinessDate)
  const control = useSettingsWriteControl(canEditOperations(account.ownerContext?.entitlementState))
  return <section className="panel space-y-4" aria-label="일별 소비 입력 마감">
    <h2 className="text-xl font-bold">일별 소비 입력 마감</h2>
    <p className="text-sm">한국 업무일 기준입니다. 소비 기록이 없는 마감일은 소비량 0으로 확인됩니다. 마감 후에도 판매·소비 기록을 정정할 수 있습니다.</p>
    <TextField label="마감 업무일 (한국)" type="date" required value={date} max={koreaBusinessDate()} disabled={control.pending}
      min={store?.createdAt ? koreaBusinessDate(new Date(store.createdAt)) : undefined}
      onChange={event => { if (!control.isBusy()) setDate(event.target.value) }} />
    {control.expired && <StatusMessage error>이용권이 만료되어 소비 마감·해제를 저장할 수 없습니다.</StatusMessage>}
    {date && <ClosureEditor key={date} storeId={storeId} date={date} control={control} />}
  </section>
}
function ClosureEditor({ storeId, date, control }) {
  const r = useSettingsResource(() => getUsageClosure(storeId, date))
  const editable = control.canEdit && !r.denied
  return <div className="space-y-3">
    <ResourceStatus resource={r} />
    {(r.loadError?.fields?.businessDate || r.error?.fields?.businessDate) && <StatusMessage error>업무일: {r.loadError?.fields?.businessDate ?? r.error.fields.businessDate}</StatusMessage>}
    {r.data && <>
      <p>마감 상태: <strong>{r.data.closed ? '마감' : '미마감'}</strong></p>
      {r.data.closedAt && <p>마감 시각 (한국): {new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'medium' }).format(new Date(r.data.closedAt))}</p>}
      {editable && <Button disabled={control.pending} onClick={() => { if (editable) void r.save(() => saveUsageClosure(storeId, date, !r.data.closed), control) }}>{r.data.closed ? '소비 마감 해제' : '소비 입력 마감'}</Button>}
    </>}
    {!editable && <StatusMessage>소비 마감·해제에는 유효한 이용권이 필요합니다. 첫 결제 전과 이용권 만료 시에는 조회만 할 수 있습니다.</StatusMessage>}
  </div>
}
