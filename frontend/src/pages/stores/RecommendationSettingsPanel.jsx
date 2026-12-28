import { t } from '../../i18n/index.js'
import { TranslatedItemName } from '../../i18n/TranslatedText.jsx'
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

/** 조회 실패와 저장 실패를 분리해 편집 중인 입력을 보존한다. */
export function ResourceStatus({ resource: r }) {
  return <>
    {r.loadError && <><FormError error={r.loadError} /><Button secondary onClick={r.retry}>{t("recommendationsettingspanel.reloadData")}</Button></>}
    {r.status === 'loading' && <StatusMessage kind="loading">{t("recommendationsettingspanel.loadingSettings")}</StatusMessage>}
    {r.status === 'empty' && <StatusMessage>{t("recommendationsettingspanel.noSettingsToDisplay")}</StatusMessage>}
    {r.refreshing && <StatusMessage kind="loading">{t("recommendationsettingspanel.refreshingItemsCurrentEditsArePreserved")}</StatusMessage>}
    {r.error !== r.loadError && <FormError error={r.error} />}
    {r.denied && <StatusMessage error>{r.denied}{" " + t("recommendationsettingspanel.inputValuesArePreserved")}</StatusMessage>}
    {r.saved && <StatusMessage kind="success">{t("recommendationsettingspanel.saved")}</StatusMessage>}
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
  return <>
    <EntryCard heading={t("recommendationsettingspanel.itemRecommendationSettings")} icon="spark" id="reorder-settings" aria-label={t("recommendationsettingspanel.itemRecommendationSettings")}
      tools={<a className="management-link ml-auto" href={`/stores/${storeId}/onboarding`}>{t("recommendationsettingspanel.backToInitialSetup")}</a>}>
      <p className="management-hint">{t("recommendationsettingspanel.unsetItemsUseA28DayDailyAverageTo")}</p>
      <ResourceStatus resource={items} />
      {items.missingNotices?.reorder && <StatusMessage error>{items.missingNotices.reorder.itemName}{" " + t("recommendationsettingspanel.itemRecommendationSettingsContext880") + " "}{items.missingNotices.reorder.action}{t("recommendationsettingspanel.failed") + " "}{items.missingNotices.reorder.message}</StatusMessage>}
      {control.expired && <StatusMessage error>{t("recommendationsettingspanel.subscriptionExpiredRecommendationAndSeasonSettingsAreReadOnly")}</StatusMessage>}
      {items.data?.length === 0 && <p>{t("recommendationspage.noItemsRegistered") + " "}<a className="underline" href={`/stores/${storeId}/items`}>{t("purchaseforms.registerItem")}</a></p>}
      {items.data?.length > 0 && <label className="grid min-w-0 gap-1 text-sm font-semibold">{t("recommendationsettingspanel.recommendationSettingsItem")}<select className="field" value={item ? selected : ''} disabled={control.pending}
          onChange={event => { if (!control.isBusy()) setSelected(event.target.value) }}>
          <option value="">{t("stocktakespage.selectAnItem")}</option>
          {items.data.map(row => <option key={row.id} value={row.id}>{row.name} · {unitLabels[row.baseUnit] ?? row.baseUnit}</option>)}
        </select></label>}
      {item && <ReorderEditor key={item.id} storeId={storeId} item={item} control={control} onMissingItem={items.refreshMissing} />}
    </EntryCard>
    <SeasonEditor storeId={storeId} entitlement={entitlement} control={control} />
  </>
}

function ReorderEditor({ storeId, item, control, onMissingItem }) {
  const r = useSettingsResource(signal => getReorderSettings(storeId, item.id, { signal }), `${storeId}:${item.id}`)
  const editable = control.canEdit && !r.denied
  const unit = unitLabels[item.baseUnit] ?? item.baseUnit
  useEffect(() => {
    const failure = r.loadError?.code === 'RESOURCE_NOT_FOUND' ? r.loadError : r.error?.code === 'RESOURCE_NOT_FOUND' ? r.error : null
    if (failure) onMissingItem?.(item.id, { section: 'reorder', itemName: item.name,
      action: failure === r.loadError ? t("entryhistory.load") : t("entrylayout.save"), message: failure.message })
  }, [r.loadError, r.error, item.id, item.name, onMissingItem])
  function change(event) { if (editable && !control.isBusy()) r.change({ ...r.data, [event.target.name]: event.target.value }) }
  const days = [['lookbackDays', t("recommendationsettingspanel.consumptionLookbackDays"), 1, true], ['coverageDays', t("recommendationsettingspanel.coverageDays"), 1, true],
    ['leadTimeDays', t("recommendationsettingspanel.leadTimeDays"), 0, r.data?.safetyStockBasis === 'LEAD_TIME_CONSUMPTION_PERCENT'], ['shelfLifeDays', t("recommendationsettingspanel.shelfLifeDays"), 1, false]]
  return <form aria-label={t("recommendationsettingspanel.editItemRecommendationRules")} className="entry-form" onSubmit={event => { event.preventDefault(); if (editable) void r.save(() => saveReorderSettings(storeId, item.id, reorderBody(r.data)), control) }}>
    <ResourceStatus resource={r} />
    {!editable && <StatusMessage>{t("recommendationsettingspanel.subscriptionExpiredItemRecommendationSettingsAreReadOnly")}</StatusMessage>}
    {r.data && <>
      <p className="management-hint"><TranslatedItemName item={item} />{" " + t("recommendationsettingspanel.baseUnit") + " "}<strong>{unit}</strong>{t("recommendationsettingspanel.enterQuantitiesInThisUnit")}</p>
      <fieldset disabled={!editable || control.pending} className="min-w-0 space-y-4">
        <div className="settings-tools">{cafeTemplates.map(template => <Button key={template.name} secondary onClick={() => { if (editable && !control.isBusy()) r.change(applyCafeTemplate(r.data, template)) }}>{template.name}{" " + t("recommendationsettingspanel.applyDefaults")}</Button>)}</div>
        <div className="management-fields reorder-fields">
          {days.map(([name, label, min, required]) => <TextField key={name} label={label} type="number" name={name} min={min} max={32767} step={1} required={required} value={r.data[name] ?? ''} onChange={change} error={r.error?.fields?.[name]} />)}
          <SettingSelect label={t("recommendationresult.consumptionAverageBasis")} name="forecastBasis" value={r.data.forecastBasis} onChange={change} error={r.error?.fields?.forecastBasis}
            options={[["DAILY_AVERAGE", t("recommendationresult.dailyAverage")], ["MONTHLY_AVERAGE", t("recommendationresult.monthlyAverage")]]} />
          <SettingSelect label={t("recommendationresult.safetyStockBasis")} name="safetyStockBasis" value={r.data.safetyStockBasis} onChange={change} error={r.error?.fields?.safetyStockBasis}
            options={[["DAILY_CONSUMPTION_PERCENT", t("recommendationresult.expectedDailyAverageConsumption")], ["LEAD_TIME_CONSUMPTION_PERCENT", t("recommendationresult.expectedLeadTimeConsumption")]]} />
          <TextField label={t("recommendationsettingspanel.safetyStockRatio0125Is025")} type="number" name="safetyStockRate" required min={0} max={1} step="0.0001" value={r.data.safetyStockRate} onChange={change} error={r.error?.fields?.safetyStockRate} />
          {['minimumOrderQuantity', 'orderMultiple'].map((name, index) => <TextField key={name} label={`${index ? t("recommendationresult.orderMultiple") : t("recommendationresult.minimumOrderQuantity")} (${unit})`} type="text" inputMode="numeric" pattern="[0-9]+" required name={name} value={r.data[name]} onChange={change} error={r.error?.fields?.[name]} />)}
        </div>
      </fieldset>
      {editable && <div className="management-actions"><Button type="submit" disabled={control.pending}>{t("recommendationsettingspanel.saveRecommendationSettings")}</Button></div>}
    </>}
  </form>
}

function SettingSelect({ label, options, error, ...props }) {
  return <label className="grid min-w-0 gap-1 text-sm font-semibold">{label}<select {...props} className="field" aria-invalid={Boolean(error)}>{options.map(([value, text]) => <option key={value} value={value}>{text}</option>)}</select>{error && <span className="text-danger">{error}</span>}</label>
}

function SeasonEditor({ storeId, entitlement, control }) {
  const r = useSettingsResource(signal => getSeasons(storeId, { signal }), `seasons:${storeId}`)
  const editable = canEditOperations(entitlement) && control.canEdit && !r.denied
  function rows(seasons) { if (editable && !control.isBusy()) r.change({ seasons }) }
  function change(index, name, value) { rows(r.data.seasons.map((row, i) => i === index ? { ...row, [name]: name === 'name' ? value : value === '' ? '' : Number(value) } : row)) }
  return <EntryCard heading={t("recommendationsettingspanel.seasonSettings")} aria-label={t("recommendationsettingspanel.seasonSettings")} id="season-settings" icon="calendar">
    <p className="management-hint">{t("recommendationsettingspanel.savingReplacesAllSeasonsEnterNonoverlappingInclusiveDatesPeriods")}</p>
    <ResourceStatus resource={r} />
    {!editable && <StatusMessage>{t("recommendationsettingspanel.seasonChangesRequireAValidSubscriptionBeforeFirstPayment")}</StatusMessage>}
    {r.data && <form className="entry-form" aria-label={t("recommendationsettingspanel.editSeasons")} onSubmit={event => { event.preventDefault(); if (editable) void r.save(() => saveSeasons(storeId, r.data.seasons), control) }}>
      {!r.data.seasons.length && <StatusMessage>{t("recommendationsettingspanel.noSavedSeasonsDefaultsSpringMarchMaySummerJune")}</StatusMessage>}
      <fieldset disabled={!editable || control.pending} className="min-w-0 space-y-4">
        {r.data.seasons.map((row, index) => <div key={index} className="season-row">
          <h3 className="font-semibold">{t("recommendationsettingspanel.season") + " "}{index + 1}</h3>
          <div className="season-fields">
            <TextField label={t("recommendationsettingspanel.seasonName", { v0: index + 1 })} value={row.name} required maxLength={50} onChange={event => change(index, 'name', event.target.value)} error={r.error?.fields?.[`seasons[${index}].name`]} />
            {['startMonth', 'startDay', 'endMonth', 'endDay'].map((name, i) => <TextField key={name} label={t("recommendationsettingspanel.seasonContext902", { v0: index + 1, v1: [t("ordertrend.startMonth"), t("recommendationsettingspanel.startDay"), t("ordertrend.endMonth"), t("recommendationsettingspanel.endDay")][i] })} type="number" required min={1} max={name.endsWith('Month') ? 12 : 31} step={1} value={row[name]} onChange={event => change(index, name, event.target.value)} error={r.error?.fields?.[`seasons[${index}].${name}`]} />)}
          </div>
          {r.error?.fields?.[`seasons[${index}]`] && <StatusMessage error>{r.error.fields[`seasons[${index}]`]}</StatusMessage>}
          <Button secondary onClick={() => rows(r.data.seasons.filter((_, i) => i !== index))}>{t("recommendationsettingspanel.season") + " "}{index + 1}{" " + t("ownerboardpage.delete")}</Button>
        </div>)}
        <div className="settings-tools">
          <Button secondary onClick={() => rows([...r.data.seasons, { name: '', startMonth: 1, startDay: 1, endMonth: 1, endDay: 1 }])}>{t("recommendationsettingspanel.addSeason")}</Button>
          <Button secondary onClick={() => rows(defaultSeasons.map(row => ({ ...row })))}>{t("recommendationsettingspanel.loadDefaultSeasons")}</Button>
          <Button secondary onClick={() => rows([])}>{t("recommendationsettingspanel.useDefaultSeasons")}</Button>
        </div>
      </fieldset>
      {editable && <div className="management-actions"><Button type="submit" disabled={control.pending}>{t("recommendationsettingspanel.saveAllSeasons")}</Button></div>}
    </form>}
  </EntryCard>
}
