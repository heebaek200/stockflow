import { localizedDateTimeFormat } from "../../i18n/format.js"
import { t } from '../../i18n/index.js'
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

/** 점원에게 조회·변경 요청을 보내지 않는 점주 전용 마감 영역이다. */
export function UsageClosurePanel(props) {
  if (props.account?.role !== 'OWNER') return null
  return <UsageClosure key={props.storeId} {...props} />
}
function UsageClosure({ account, storeId, store }) {
  const [date, setDate] = useState('')
  const [open, setOpen] = useState(false)
  const control = useSettingsWriteControl(canEditOperations(account.ownerContext?.entitlementState))
  const today = koreaBusinessDate()
  const min = store?.createdAt ? koreaBusinessDate(new Date(store.createdAt)) : undefined
  const valid = date && date <= today && (!min || date >= min)
  return <>
    <Button title={t("usageclosurepanel.dailyConsumptionInputClosing")} aria-haspopup="dialog" onClick={() => { setDate(today); setOpen(true) }}>
      <Icon name="check" size={16} />{t("usageclosurepanel.closeConsumptionInput")}</Button>
    {open && <DetailDialog title={t("usageclosurepanel.dailyConsumptionInputClosing")} busy={control.pending}
      onClose={() => { if (!control.isBusy()) setOpen(false) }}>
      <div className="space-y-4">
        <TextField label={t("usageclosurepanel.closingBusinessDateKorea")} type="date" required value={date} max={today} min={min}
          disabled={control.pending} error={!valid && t("usageclosurepanel.selectABusinessDateFromTheStoreOpeningDate")}
          onChange={event => { if (!control.isBusy()) setDate(event.target.value) }} />
        <p className="text-sm text-muted">{t("usageclosurepanel.closedDaysWithoutConsumptionRecordsCountAsConfirmedZero")}</p>
        {control.expired && <StatusMessage error>{t("usageclosurepanel.subscriptionExpiredConsumptionClosingOrReopeningCannotBeSaved")}</StatusMessage>}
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
    {(r.loadError?.fields?.businessDate || r.error?.fields?.businessDate) && <StatusMessage error>{t("usageclosurepanel.businessDate") + " "}{r.loadError?.fields?.businessDate ?? r.error.fields.businessDate}</StatusMessage>}
    {r.data && <>
      <p>{t("usageclosurepanel.closingStatus") + " "}<strong>{r.data.closed ? t("usageclosurepanel.closed") : t("usageclosurepanel.openForInput")}</strong></p>
      {r.data.closedAt && <p>{t("usageclosurepanel.closingTimeKorea") + " "}{localizedDateTimeFormat({ timeZone: 'Asia/Seoul', dateStyle: 'medium', timeStyle: 'medium' }).format(new Date(r.data.closedAt))}</p>}
      {editable && <Button className="w-full" disabled={control.pending} onClick={() => { if (editable) void r.save(() => saveUsageClosure(storeId, date, !r.data.closed), control) }}>{r.data.closed ? t("usageclosurepanel.reopenConsumptionInput") : t("usageclosurepanel.closeConsumptionInput")}</Button>}
    </>}
    {!editable && <StatusMessage>{t("usageclosurepanel.closingOrReopeningConsumptionRequiresAValidSubscriptionBefore")}</StatusMessage>}
  </div>
}
