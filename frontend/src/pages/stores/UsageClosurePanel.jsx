import { useState } from 'react'
import { getUsageClosure, saveUsageClosure } from '../../api/recommendationSettingsApi.js'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { koreaBusinessDate, canEditOperations } from './recommendationSettingsState.js'
import { useSettingsResource, useSettingsWriteControl } from './useSettingsResource.js'
import { ResourceStatus } from './RecommendationSettingsPanel.jsx'
import { EntitlementNotice } from '../AccessErrorPage.jsx'

/** 점원에게 조회·변경 요청을 보내지 않는 점주 전용 마감 영역이다. */
export function UsageClosurePanel(props) {
  if (props.account?.role !== 'OWNER') return null
  return <UsageClosure key={props.storeId} {...props} />
}
function UsageClosure({ account, storeId, store }) {
  const [date, setDate] = useState('')
  const [open, setOpen] = useState(false)
  const expired = account.ownerContext?.entitlementState === 'INACTIVE'
  const control = useSettingsWriteControl(canEditOperations(account.ownerContext?.entitlementState), expired)
  const today = koreaBusinessDate()
  const min = store?.createdAt ? koreaBusinessDate(new Date(store.createdAt)) : undefined
  const valid = date && date <= today && (!min || date >= min)
  return <>
    <Button title="일별 소비 입력 마감" aria-haspopup="dialog" onClick={() => { setDate(today); setOpen(true) }}>
      <Icon name="check" size={16} />소비 입력 마감
    </Button>
    {open && <DetailDialog title="일별 소비 입력 마감" busy={control.pending}
      onClose={() => { if (!control.isBusy()) setOpen(false) }}>
      <div className="space-y-4">
        <TextField label="마감 업무일 (한국)" type="date" required value={date} max={today} min={min}
          disabled={control.pending} error={!valid && '점포 개설일부터 오늘까지의 업무일을 선택해 주세요.'}
          onChange={event => { if (!control.isBusy()) setDate(event.target.value) }} />
        <p className="text-sm text-muted">소비 기록이 없는 마감일은 소비량 0으로 확인됩니다. 마감 후에도 판매·소비 기록을 정정할 수 있습니다.</p>
        {expired && <EntitlementNotice account={account} expired />}
        {valid && <ClosureEditor key={date} storeId={storeId} date={date} control={control} />}
      </div>
    </DetailDialog>}
  </>
}

/** 업무일 변경 시 이전 상태를 폐기하고 조회가 끝나야 저장을 허용한다. */
function ClosureEditor({ storeId, date, control }) {
  const r = useSettingsResource(signal => getUsageClosure(storeId, date, { signal }), `${storeId}:${date}`)
  const editable = control.canEdit && !r.denied
  return <div className="space-y-3">
    <ResourceStatus resource={r} />
    {(r.loadError?.fields?.businessDate || r.error?.fields?.businessDate) && <StatusMessage error>업무일: {r.loadError?.fields?.businessDate ?? r.error.fields.businessDate}</StatusMessage>}
    {r.data && <>
      <p>마감 상태 <strong>{r.data.closed ? '마감' : '미마감'}</strong></p>
      {r.data.closedAt && <p>마감 시각 (한국) {new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'medium' }).format(new Date(r.data.closedAt))}</p>}
      {editable && <Button className="w-full" disabled={control.pending} onClick={() => { if (editable) void r.save(() => saveUsageClosure(storeId, date, !r.data.closed), control) }}>{r.data.closed ? '소비 마감 해제' : '소비 입력 마감'}</Button>}
    </>}
    {!editable && (control.expired ? <EntitlementNotice account={{ role: 'OWNER' }} expired />
      : <StatusMessage>소비 마감·해제에는 유효한 이용권이 필요합니다. 첫 결제 전에는 조회만 할 수 있습니다.</StatusMessage>)}
  </div>
}
