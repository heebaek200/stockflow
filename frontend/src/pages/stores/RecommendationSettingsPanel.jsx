import { EntryCard } from '../inventory/EntryLayout.jsx'
import { unitLabels } from '../items/itemDisplay.js'
import { useEffect, useState } from 'react'
import { getReorderSettings, saveReorderSettings, getSeasons, saveSeasons } from '../../api/recommendationSettingsApi.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useSettingsResource, useSettingsWriteControl } from './useSettingsResource.js'
import { useStoreSettingsItems } from './useStoreSettingsItems.js'
import { applyCafeTemplate, cafeTemplates, canEditOperations, canEditReorder, defaultSeasons, reorderBody } from './recommendationSettingsState.js'
import { AccessErrorNotice, EntitlementNotice } from '../AccessErrorPage.jsx'

/** 조회 실패와 저장 실패를 분리해 편집 중인 입력을 보존한다. */
export function ResourceStatus({ resource: r }) {
  return <>
    {r.loadError && <><FormError error={r.loadError} /><Button secondary onClick={r.retry}>다시 불러오기</Button></>}
    {r.status === 'loading' && <StatusMessage kind="loading">설정을 불러오는 중입니다.</StatusMessage>}
    {r.status === 'empty' && <StatusMessage>표시할 설정 정보가 없습니다.</StatusMessage>}
    {r.refreshing && <StatusMessage kind="loading">품목 목록을 갱신하는 중입니다. 현재 편집 내용은 유지됩니다.</StatusMessage>}
    {r.error !== r.loadError && r.error?.code === 'ACCESS_DENIED' && <AccessErrorNotice error={r.error} account={{ role: 'OWNER' }} />}
    {r.error !== r.loadError && !['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(r.error?.code) && <FormError error={r.error} />}
    {r.denied && !['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED'].includes(r.error?.code) && <StatusMessage error>{r.denied} 입력값은 유지됩니다.</StatusMessage>}
    {r.saved && <StatusMessage kind="success">저장했습니다.</StatusMessage>}
  </>
}

export function RecommendationSettingsPanel(props) {
  if (props.account?.role !== 'OWNER') return null
  return props.itemCatalog ? <RecommendationSettings key={props.storeId} {...props} />
    : <IndependentRecommendationSettings key={props.storeId} {...props} />
}

function IndependentRecommendationSettings(props) {
  const itemCatalog = useStoreSettingsItems(props.storeId, true)
  return <RecommendationSettings {...props} itemCatalog={itemCatalog} />
}

function RecommendationSettings({ storeId, account, itemCatalog: items, onSeasonsSaved }) {
  const [selected, setSelected] = useState('')
  const item = items.data?.find(row => String(row.id) === selected)
  const entitlement = account.ownerContext?.entitlementState
  const control = useSettingsWriteControl(canEditReorder(entitlement), entitlement === 'INACTIVE')
  return <>
    <EntryCard heading="품목 추천 설정" icon="spark" id="reorder-settings" aria-label="품목 추천 설정"
      tools={<a className="management-link ml-auto" href={`/stores/${storeId}/onboarding`}>첫 설정으로 돌아가기</a>}>
      <p className="management-hint">설정하지 않은 품목은 28일간의 일평균을 기준으로 7일분을 추천합니다. 안전재고 비율은 40%, 최소 주문 수량과 발주 단위는 각각 1입니다.</p>
      <ResourceStatus resource={items} />
      {items.missingNotices?.reorder && (
          <StatusMessage error traceId={items.missingNotices.reorder.traceId}>
            {items.missingNotices.reorder.itemName} 품목의 추천 설정
            {items.missingNotices.reorder.action}에 실패했습니다.{' '}
            {items.missingNotices.reorder.message}
          </StatusMessage>
      )}
      {control.expired && (
          <EntitlementNotice
              account={{ role: 'OWNER' }}
              expired
              error={control.denialError}
          />
      )}
      {items.data?.length === 0 && <p>등록된 품목이 없습니다. <a className="underline" href={`/stores/${storeId}/items`}>품목 등록하기</a></p>}
      {items.data?.length > 0 && <label className="grid min-w-0 gap-1 text-sm font-semibold">추천 설정 품목
        <select className="field" value={item ? selected : ''} disabled={control.pending}
          onChange={event => { if (!control.isBusy()) setSelected(event.target.value) }}>
          <option value="">품목을 선택해 주세요</option>
          {items.data.map(row => <option key={row.id} value={row.id}>{row.name} · {unitLabels[row.baseUnit] ?? row.baseUnit}</option>)}
        </select></label>}
      {item && <ReorderEditor key={item.id} storeId={storeId} item={item} control={control} onMissingItem={items.refreshMissing} />}
    </EntryCard>
    <SeasonEditor storeId={storeId} entitlement={entitlement} control={control} onSaved={onSeasonsSaved} />
  </>
}

function ReorderEditor({ storeId, item, control, onMissingItem }) {
  const r = useSettingsResource(signal => getReorderSettings(storeId, item.id, { signal }), `${storeId}:${item.id}`)
  const editable = control.canEdit && !r.denied
  const unit = unitLabels[item.baseUnit] ?? item.baseUnit
  const lookbackDays = r.data?.lookbackDays === '' ? null : Number(r.data?.lookbackDays)
  const storeHistoryUnavailable = Number.isInteger(lookbackDays) && lookbackDays >= 1 && lookbackDays <= 6
  useEffect(() => {
    const failure = r.loadError?.code === 'RESOURCE_NOT_FOUND' ? r.loadError : r.error?.code === 'RESOURCE_NOT_FOUND' ? r.error : null
    if (failure) onMissingItem?.(item.id, { section: 'reorder', itemName: item.name,
      action: failure === r.loadError ? '조회' : '저장', message: failure.message, traceId: failure.traceId })
  }, [r.loadError, r.error, item.id, item.name, onMissingItem])
  function change(event) { if (editable && !control.isBusy()) r.change({ ...r.data, [event.target.name]: event.target.value }) }
  const days = [['lookbackDays', '소비량 참조 기간 (일)', 1, true], ['coverageDays', '커버 기간 (일)', 1, true],
    ['leadTimeDays', '납품 소요 기간 (일)', 0, r.data?.safetyStockBasis === 'LEAD_TIME_CONSUMPTION_PERCENT'], ['shelfLifeDays', '유통기한 (일)', 1, false]]
  return <form aria-label="품목 추천 기준 편집" className="entry-form" onSubmit={event => { event.preventDefault(); if (editable) void r.save(() => saveReorderSettings(storeId, item.id, reorderBody(r.data)), control) }}>
    <ResourceStatus resource={r} />
    {!editable && !control.expired && !r.denied && <EntitlementNotice account={{ role: 'OWNER' }} />}
    {r.data && <>
      <p className="management-hint">{item.name} · 기준 단위 <strong>{unit}</strong>로 수량을 입력하세요.</p>
      <fieldset disabled={!editable || control.pending} className="min-w-0 space-y-4">
        <div className="settings-tools">{cafeTemplates.map(template => <Button key={template.name} secondary onClick={() => { if (editable && !control.isBusy()) r.change(applyCafeTemplate(r.data, template)) }}>{template.name} 기본값 적용</Button>)}</div>
        <div className="management-fields reorder-fields">
          {days.map(([name, label, min, required]) => name === 'lookbackDays'
            ? <div key={name} className="grid gap-1">
              <TextField label={label} type="number" name={name} min={min} max={32767} step={1} required={required} value={r.data[name] ?? ''} onChange={change} error={r.error?.fields?.[name]} />
              <p className="management-hint">매장 이력 추천에는 실입고 10회 이상과 참조 기간 내 소비 관측일 7일 이상이 필요합니다.</p>
              {storeHistoryUnavailable && <StatusMessage warning>이 기간으로는 매장 이력을 사용할 수 없습니다. 비교 가능한 상권 자료가 있어야 추천을 받을 수 있습니다.</StatusMessage>}
            </div>
            : <TextField key={name} label={label} type="number" name={name} min={min} max={32767} step={1} required={required} value={r.data[name] ?? ''} onChange={change} error={r.error?.fields?.[name]} />)}
          <SettingSelect label="예상 소모량 평균 기준" name="forecastBasis" value={r.data.forecastBasis} onChange={change} error={r.error?.fields?.forecastBasis}
            options={[["DAILY_AVERAGE", '일평균'], ["MONTHLY_AVERAGE", '월평균']]} />
          <SettingSelect label="안전재고 기준" name="safetyStockBasis" value={r.data.safetyStockBasis} onChange={change} error={r.error?.fields?.safetyStockBasis}
            options={[["DAILY_CONSUMPTION_PERCENT", '일평균 예상 소모량'], ["LEAD_TIME_CONSUMPTION_PERCENT", '납품 소요 기간 예상 소모량']]} />
          <TextField label="안전재고 비율 (0~1, 25%는 0.25)" type="number" name="safetyStockRate" required min={0} max={1} step="0.0001" value={r.data.safetyStockRate} onChange={change} error={r.error?.fields?.safetyStockRate} />
          {['minimumOrderQuantity', 'orderMultiple'].map((name, index) => <TextField key={name} label={`${index ? '발주 단위' : '최소 주문 수량'} (${unit})`} type="text" inputMode="numeric" pattern="[0-9]+" required name={name} value={r.data[name]} onChange={change} error={r.error?.fields?.[name]} />)}
        </div>
      </fieldset>
      {editable && <div className="management-actions"><Button type="submit" disabled={control.pending}>추천 설정 저장</Button></div>}
    </>}
  </form>
}

function SettingSelect({ label, options, error, ...props }) {
  return <label className="grid min-w-0 gap-1 text-sm font-semibold">{label}<select {...props} className="field" aria-invalid={Boolean(error)}>{options.map(([value, text]) => <option key={value} value={value}>{text}</option>)}</select>{error && <span className="text-danger">{error}</span>}</label>
}

function SeasonEditor({ storeId, entitlement, control, onSaved }) {
  const r = useSettingsResource(signal => getSeasons(storeId, { signal }), `seasons:${storeId}`)
  const editable = canEditOperations(entitlement) && control.canEdit && !r.denied
  /** 저장이 끝나면 점포 삭제 조건도 다시 확인한다. */
  async function persistSeasons() {
    const result = await saveSeasons(storeId, r.data.seasons)
    onSaved?.()
    return result
  }
  function rows(seasons) { if (editable && !control.isBusy()) r.change({ seasons }) }
  function change(index, name, value) { rows(r.data.seasons.map((row, i) => i === index ? { ...row, [name]: name === 'name' ? value : value === '' ? '' : Number(value) } : row)) }
  return <EntryCard heading="시즌 설정" aria-label="시즌 설정" id="season-settings" icon="calendar">
    <p className="management-hint">저장하면 시즌 목록 전체가 바뀝니다. 시작일과 종료일을 포함해 기간이 겹치지 않게 입력하세요. 연말을 넘는 기간과 2월 29일도 사용할 수 있습니다.</p>
    <ResourceStatus resource={r} />
    {!editable && !control.expired && !r.denied && <EntitlementNotice account={{ role: 'OWNER' }} />}
    {r.data && <form className="entry-form" aria-label="시즌 편집" onSubmit={event => { event.preventDefault(); if (editable) void r.save(persistSeasons, control) }}>
      {editable && !r.data.seasons.length && <StatusMessage>저장된 시즌이 없어 봄 3~5월 · 여름 6~8월 · 가을 9~11월 · 겨울 12~2월 기본 시즌을 사용합니다.</StatusMessage>}
      <fieldset disabled={!editable || control.pending} className="min-w-0 space-y-4">
        {r.data.seasons.map((row, index) => <div key={index} className="season-row">
          <h3 className="font-semibold">시즌 {index + 1}</h3>
          <div className="season-fields">
            <TextField label={`시즌 ${index + 1} 이름`} value={row.name} required maxLength={50} onChange={event => change(index, 'name', event.target.value)} error={r.error?.fields?.[`seasons[${index}].name`]} />
            {['startMonth', 'startDay', 'endMonth', 'endDay'].map((name, i) => <TextField key={name} label={`시즌 ${index + 1} ${['시작 월', '시작 일', '종료 월', '종료 일'][i]}`} type="number" required min={1} max={name.endsWith('Month') ? 12 : 31} step={1} value={row[name]} onChange={event => change(index, name, event.target.value)} error={r.error?.fields?.[`seasons[${index}].${name}`]} />)}
          </div>
          {r.error?.fields?.[`seasons[${index}]`] && <StatusMessage error>{r.error.fields[`seasons[${index}]`]}</StatusMessage>}
          <Button secondary onClick={() => rows(r.data.seasons.filter((_, i) => i !== index))}>시즌 {index + 1} 삭제</Button>
        </div>)}
        <div className="settings-tools">
          <Button secondary onClick={() => rows([...r.data.seasons, { name: '', startMonth: 1, startDay: 1, endMonth: 1, endDay: 1 }])}>시즌 추가</Button>
          <Button secondary onClick={() => rows(defaultSeasons.map(row => ({ ...row })))}>기본 시즌 목록 불러오기</Button>
          <Button secondary onClick={() => rows([])}>기본 시즌 사용</Button>
        </div>
      </fieldset>
      {editable && <div className="management-actions"><Button type="submit" disabled={control.pending}>시즌 전체 저장</Button></div>}
    </form>}
  </EntryCard>
}
