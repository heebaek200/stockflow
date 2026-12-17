import { useEffect, useRef, useState } from 'react'
import { getReorderSettings, saveReorderSettings, getSeasons, saveSeasons } from '../../api/recommendationSettingsApi.js'
import { TextField } from '../../components/forms/TextField.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useSettingsResource, useSettingsWriteControl } from './useSettingsResource.js'
import { useStoreSettingsItems } from './useStoreSettingsItems.js'
import { applyCafeTemplate, cafeTemplates, canEditOperations, canEditReorder, defaultSeasons, reorderBody } from './recommendationSettingsState.js'

/** 조회 실패와 저장 실패를 분리해 편집 중인 입력을 보존한다. */
export function ResourceStatus({ resource: r }) {
  return <>
    {r.loadError && <><FormError error={r.loadError} /><Button secondary onClick={r.retry}>다시 불러오기</Button></>}
    {!r.data && !r.loadError && <StatusMessage>설정을 불러오는 중입니다.</StatusMessage>}
    {r.refreshing && <StatusMessage>품목 목록을 갱신하는 중입니다. 현재 편집 내용은 유지됩니다.</StatusMessage>}
    {r.error !== r.loadError && <FormError error={r.error} />}
    {r.denied && <StatusMessage error>{r.denied} 입력값은 유지됩니다.</StatusMessage>}
    {r.saved && <StatusMessage>저장했습니다.</StatusMessage>}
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

function RecommendationSettings({ storeId, account, itemCatalog: items }) {
  const [selected, setSelected] = useState('')
  const item = items.data?.find(row => String(row.id) === selected)
  const entitlement = account.ownerContext?.entitlementState
  const control = useSettingsWriteControl(canEditReorder(entitlement))
  const target = useRef(null)
  const scrolled = useRef(false)
  useEffect(() => {
    if (location.hash !== '#reorder-settings') return
    const skip = () => { scrolled.current = true }
    const events = ['wheel', 'touchstart', 'pointerdown', 'keydown']
    events.forEach(name => window.addEventListener(name, skip, { passive: true }))
    return () => events.forEach(name => window.removeEventListener(name, skip))
  }, [])
  useEffect(() => {
    if (!scrolled.current && (items.data || items.loadError) && location.hash === '#reorder-settings') {
      scrolled.current = true
      target.current?.scrollIntoView({ block: 'start' })
    }
  }, [items.data, items.loadError])
  return <>
    <section ref={target} className="panel min-w-0 space-y-4" id="reorder-settings" aria-label="품목 추천 설정">
      <h2 className="text-xl font-bold">품목 추천 설정</h2>
      <p className="text-sm">서버의 현재 설정을 표시합니다. 미설정 품목은 28일 참조 · 7일 커버 · 일평균 기준 · 안전재고 40% · 최소 주문 수량과 발주 단위 각각 1입니다.</p>
      <ResourceStatus resource={items} />
      {items.missingNotices?.reorder && <StatusMessage error>{items.missingNotices.reorder.itemName} 품목의 추천 설정 {items.missingNotices.reorder.action}에 실패했습니다. {items.missingNotices.reorder.message}</StatusMessage>}
      {control.expired && <StatusMessage error>이용권이 만료되어 추천·시즌 설정을 조회만 할 수 있습니다.</StatusMessage>}
      {items.data?.length === 0 && <p>등록된 품목이 없습니다. <a className="underline" href={`/stores/${storeId}/items`}>품목 등록하기</a></p>}
      {items.data?.length > 0 && <label className="grid min-w-0 gap-1">추천 설정 품목
        <select className="w-full min-w-0 max-w-full rounded-lg border p-2" value={item ? selected : ''} disabled={control.pending}
          onChange={event => { if (!control.isBusy()) setSelected(event.target.value) }}>
          <option value="">품목을 선택해 주세요</option>
          {items.data.map(row => <option key={row.id} value={row.id}>{row.name} · {row.baseUnit}</option>)}
        </select></label>}
      {item && <ReorderEditor key={item.id} storeId={storeId} item={item} control={control} onMissingItem={items.refreshMissing} />}
      <a className="inline-block text-sm underline" href={`/stores/${storeId}/onboarding`}>첫 설정으로 돌아가기</a>
    </section>
    <SeasonEditor storeId={storeId} entitlement={entitlement} control={control} />
  </>
}

function ReorderEditor({ storeId, item, control, onMissingItem }) {
  const r = useSettingsResource(() => getReorderSettings(storeId, item.id))
  const editable = control.canEdit && !r.denied
  useEffect(() => {
    const failure = r.loadError?.code === 'RESOURCE_NOT_FOUND' ? r.loadError : r.error?.code === 'RESOURCE_NOT_FOUND' ? r.error : null
    if (failure) onMissingItem?.(item.id, { section: 'reorder', itemName: item.name,
      action: failure === r.loadError ? '조회' : '저장', message: failure.message })
  }, [r.loadError, r.error, item.id, item.name, onMissingItem])
  function change(event) { if (editable && !control.isBusy()) r.change({ ...r.data, [event.target.name]: event.target.value }) }
  const days = [['lookbackDays', '소비량 참조 기간 (일)', 1, true], ['coverageDays', '커버 기간 (일)', 1, true],
    ['leadTimeDays', '납품 소요 기간 (일)', 0, r.data?.safetyStockBasis === 'LEAD_TIME_CONSUMPTION_PERCENT'], ['shelfLifeDays', '유통기한 (일)', 1, false]]
  return <form className="min-w-0 space-y-4" onSubmit={event => { event.preventDefault(); if (editable) void r.save(() => saveReorderSettings(storeId, item.id, reorderBody(r.data)), control) }}>
    <ResourceStatus resource={r} />
    {!editable && <StatusMessage>이용권이 만료되어 품목 추천 설정을 조회만 할 수 있습니다.</StatusMessage>}
    {r.data && <>
      <p className="min-w-0 break-all">{item.name} · 기준 단위 <strong>{item.baseUnit}</strong> (수량은 기준 단위로 입력)</p>
      <fieldset disabled={!editable || control.pending} className="min-w-0 space-y-4">
        <div className="flex min-w-0 flex-wrap gap-2">{cafeTemplates.map(template => <Button key={template.name} secondary onClick={() => { if (editable && !control.isBusy()) r.change(applyCafeTemplate(r.data, template)) }}>{template.name} 기본값 적용</Button>)}</div>
        <div className="grid min-w-0 gap-4 sm:grid-cols-2">
          {days.map(([name, label, min, required]) => <TextField key={name} label={label} type="number" name={name} min={min} max={32767} step={1} required={required} value={r.data[name] ?? ''} onChange={change} error={r.error?.fields?.[name]} />)}
          <SettingSelect label="예상 소모량 평균 기준" name="forecastBasis" value={r.data.forecastBasis} onChange={change} error={r.error?.fields?.forecastBasis}
            options={[["DAILY_AVERAGE", '일평균'], ["MONTHLY_AVERAGE", '월평균']]} />
          <SettingSelect label="안전재고 기준" name="safetyStockBasis" value={r.data.safetyStockBasis} onChange={change} error={r.error?.fields?.safetyStockBasis}
            options={[["DAILY_CONSUMPTION_PERCENT", '일평균 예상 소모량'], ["LEAD_TIME_CONSUMPTION_PERCENT", '납품 소요 기간 예상 소모량']]} />
          <TextField label="안전재고 비율 (0~1, 25%는 0.25)" type="number" name="safetyStockRate" required min={0} max={1} step="0.0001" value={r.data.safetyStockRate} onChange={change} error={r.error?.fields?.safetyStockRate} />
          {['minimumOrderQuantity', 'orderMultiple'].map((name, index) => <TextField key={name} label={`${index ? '발주 단위' : '최소 주문 수량'} (${item.baseUnit})`} type="text" inputMode="numeric" pattern="[0-9]+" required name={name} value={r.data[name]} onChange={change} error={r.error?.fields?.[name]} />)}
        </div>
      </fieldset>
      {editable && <Button type="submit" disabled={control.pending}>추천 설정 저장</Button>}
    </>}
  </form>
}

function SettingSelect({ label, options, error, ...props }) {
  return <label className="grid min-w-0 gap-1 text-sm font-semibold">{label}<select {...props} className="w-full min-w-0 rounded-lg border p-2" aria-invalid={Boolean(error)}>{options.map(([value, text]) => <option key={value} value={value}>{text}</option>)}</select>{error && <span className="text-red-700">{error}</span>}</label>
}

function SeasonEditor({ storeId, entitlement, control }) {
  const r = useSettingsResource(() => getSeasons(storeId))
  const editable = canEditOperations(entitlement) && control.canEdit && !r.denied
  function rows(seasons) { if (editable && !control.isBusy()) r.change({ seasons }) }
  function change(index, name, value) { rows(r.data.seasons.map((row, i) => i === index ? { ...row, [name]: name === 'name' ? value : value === '' ? '' : Number(value) } : row)) }
  return <section className="panel min-w-0 space-y-4" aria-label="시즌 설정">
    <h2 className="text-xl font-bold">시즌 설정</h2>
    <p className="text-sm">시즌 목록 전체를 교체합니다. 시작·종료일을 포함하며 연말을 넘는 구간과 2월 29일을 사용할 수 있습니다. 날짜 중첩은 허용되지 않습니다.</p>
    <ResourceStatus resource={r} />
    {!editable && <StatusMessage>시즌 변경에는 유효한 이용권이 필요합니다. 첫 결제 전과 이용권 만료 시에는 조회만 할 수 있습니다.</StatusMessage>}
    {r.data && <form className="min-w-0 space-y-4" onSubmit={event => { event.preventDefault(); if (editable) void r.save(() => saveSeasons(storeId, r.data.seasons), control) }}>
      {!r.data.seasons.length && <StatusMessage>저장된 시즌이 없어 봄 3~5월 · 여름 6~8월 · 가을 9~11월 · 겨울 12~2월 기본 시즌을 사용합니다.</StatusMessage>}
      <fieldset disabled={!editable || control.pending} className="min-w-0 space-y-4">
        {r.data.seasons.map((row, index) => <div key={index} className="rounded-lg border p-3 space-y-3">
          <h3 className="font-semibold">시즌 {index + 1}</h3>
          <div className="grid min-w-0 gap-3 sm:grid-cols-5">
            <TextField label={`시즌 ${index + 1} 이름`} value={row.name} required maxLength={50} onChange={event => change(index, 'name', event.target.value)} error={r.error?.fields?.[`seasons[${index}].name`]} />
            {['startMonth', 'startDay', 'endMonth', 'endDay'].map((name, i) => <TextField key={name} label={`시즌 ${index + 1} ${['시작 월', '시작 일', '종료 월', '종료 일'][i]}`} type="number" required min={1} max={name.endsWith('Month') ? 12 : 31} step={1} value={row[name]} onChange={event => change(index, name, event.target.value)} error={r.error?.fields?.[`seasons[${index}].${name}`]} />)}
          </div>
          {r.error?.fields?.[`seasons[${index}]`] && <StatusMessage error>{r.error.fields[`seasons[${index}]`]}</StatusMessage>}
          <Button secondary onClick={() => rows(r.data.seasons.filter((_, i) => i !== index))}>시즌 {index + 1} 삭제</Button>
        </div>)}
        <div className="flex flex-wrap gap-2">
          <Button secondary onClick={() => rows([...r.data.seasons, { name: '', startMonth: 1, startDay: 1, endMonth: 1, endDay: 1 }])}>시즌 추가</Button>
          <Button secondary onClick={() => rows(defaultSeasons.map(row => ({ ...row })))}>기본 시즌 목록 불러오기</Button>
          <Button secondary onClick={() => rows([])}>기본 시즌 사용</Button>
        </div>
      </fieldset>
      {editable && <Button type="submit" disabled={control.pending}>시즌 전체 저장</Button>}
    </form>}
  </section>
}
