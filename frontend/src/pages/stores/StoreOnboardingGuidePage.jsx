import { t } from '../../i18n/index.js'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { Icon } from '../../components/ui/Icon.jsx'
import { cafeTemplates } from './recommendationSettingsState.js'
import { useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { routes } from '../../app/routes.js'
import { confirmStoreOnboardingStep, getStoreOnboarding } from '../../api/storeApi.js'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { Button } from '../../components/ui/Button.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { onboardingProgress } from './onboardingSteps.js'
import { canConfirmOnboardingSettings } from './storeOnboardingPolicy.js'
import {
  createOnboardingConfirmationGate,
  onboardingConfirmationButtonState,
  submitOnboardingConfirmation,
} from './storeOnboardingConfirmation.js'

const confirmableSteps = new Set(['REORDER_SETTINGS', 'ALERT_SETTINGS'])

/** 이용권과 단계 상태가 확인 요청을 허용할 때만 완료 버튼을 표시한다. */
export function StoreOnboardingConfirmationButton({ account, step, action, onConfirm }) {
  if (step.completedAt || !canConfirmOnboardingSettings(account) || !confirmableSteps.has(step.code)) return null
  const confirmation = onboardingConfirmationButtonState(action, step.code)
  return <Button secondary disabled={confirmation.disabled} onClick={() => void onConfirm(step.code)}>
    {confirmation.confirming ? t("storeonboardingguidepage.checking") : t("storeonboardingguidepage.setupVerified")}
  </Button>
}

/** 서버의 점포별 체크리스트로 첫 설정을 이어가고 확인 결과를 저장한다. */
export function StoreOnboardingGuidePage({ account, storeId }) {
  const [action, setAction] = useState({ code: null, errorCode: null, error: null })
  const [reloadKey, setReloadKey] = useState(0)
  const confirmationGate = useRef(null)
  if (!confirmationGate.current) confirmationGate.current = createOnboardingConfirmationGate()
  const request = useMemo(() => createLatestRequest(
    signal => getStoreOnboarding(storeId, { signal }),
    {
      mapData: result => onboardingProgress(result?.steps),
      isEmpty: steps => steps.length === 0,
      initialStatus: 'loading',
    },
  ), [storeId, reloadKey])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  const [stepsOverride, setStepsOverride] = useState()
  const steps = stepsOverride?.request === request ? stepsOverride.steps : state.data ?? []
  const loading = state.pending
  const loadError = state.error
  const entitlementState = account?.ownerContext?.entitlementState
  const completedCount = steps.filter(step => step.completedAt).length

  useEffect(() => {
    void request.load()
    return request.cancel
  }, [request])

  function updateSteps(update) {
    const next = typeof update === 'function' ? update(steps) : update
    setStepsOverride({ request, steps: next })
  }

  async function confirm(stepCode) {
    return confirmationGate.current.run(() => submitOnboardingConfirmation({
      stepCode,
      send: code => confirmStoreOnboardingStep(storeId, code),
      setSteps: updateSteps,
      setAction,
    }))
  }

  const ready = !loading && !loadError
  const expired = entitlementState === 'INACTIVE'
  return <section className="management-page">
    <header className="management-title">
      <h1 className="page-title">{t("storeonboardingguidepage.initialSetup")}</h1>
      {ready && <a className="management-link" href={routes.storeDashboard(storeId)}>{t("storeonboardingguidepage.goToDashboard")}<Icon name="right" size={16} /></a>}
    </header>
    {(entitlementState === 'NOT_PURCHASED' || expired) && <div className="onboarding-notice">
      <div>
        <h2 className="font-bold">{expired ? t("storeonboardingguidepage.subscriptionExpiredSettingChangesAreRestricted") : t("storeonboardingguidepage.finishSetupToStartOperations")}</h2>
        <p className="management-hint">{expired ? t("storeonboardingguidepage.renewTheSubscriptionToChangeInitialSetup")
          : t("storeonboardingguidepage.beforeFirstPaymentStoreSetupAndPaymentAreAvailable")}</p>
      </div>
      <a className="action action-primary" href={routes.billing}>{expired ? t("storeonboardingguidepage.renewSubscription") : t("billingpage.subscriptionPayment")}</a>
    </div>}

    <div className="onboarding-grid">
      <EntryCard heading={t("storeonboardingguidepage.gettingStartedChecklist")} icon="checklist" tools={ready && <span className="management-count">{completedCount}/{steps.length}{" " + t("storeonboardingguidepage.completed")}</span>}>
        {loading && <StatusMessage kind="loading">{t("storeonboardingguidepage.loadingSetupProgress")}</StatusMessage>}
        {!loading && loadError && <>
          <FormError error={loadError} />
          <p className="management-hint">{t("storeonboardingguidepage.unableToVerifyCompletionExistingSettingsRemainUnchanged")}</p>
          <Button secondary onClick={() => setReloadKey(value => value + 1)}>{t("recommendationsettingspanel.reloadData")}</Button>
        </>}
        {ready && <>
          <progress aria-label={t("storeonboardingguidepage.initialSetupProgress")} max={steps.length} value={completedCount} />
          <ol className="setup-steps">
            {steps.map((step, index) => {
              const complete = Boolean(step.completedAt)
              return <li key={step.code}>
                <span className="step-symbol" data-complete={complete} aria-label={complete ? t("storeonboardingguidepage.completed") : t("storeonboardingguidepage.step", { v0: index + 1 })}>
                  {complete ? <Icon name="check" /> : index + 1}
                </span>
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <h3 className="font-bold">{step.title}</h3>
                    <span className={complete ? 'text-xs text-accent' : 'text-xs text-muted'} role="status">{complete ? t("storeonboardingguidepage.completed") : t("storeonboardingguidepage.inputRequired")}</span>
                  </div>
                  <p className="management-hint">{step.description}</p>
                  {action.errorCode === step.code && action.error && <FormError error={action.error} />}
                </div>
                {!complete && <div className="step-tools">
                  <a className="management-link" href={step.href(storeId)}>{t("storeonboardingguidepage.openSettings")}<Icon name="right" size={15} /></a>
                  <StoreOnboardingConfirmationButton account={account} step={step} action={action} onConfirm={confirm} />
                </div>}
              </li>
            })}
          </ol>
          {completedCount === steps.length && <StatusMessage kind="success">{t("storeonboardingguidepage.allInitialSetupCompletedViewOperationsOnTheStore")}</StatusMessage>}
        </>}
      </EntryCard>
      <EntryCard heading={t("storeonboardingguidepage.cafeOperationsTemplate")} icon="coffee">
        <p className="management-hint">{t("storeonboardingguidepage.applyAndAdjustRecommendationDefaultsForEachItemS")}</p>
        <ul className="template-list">
          {cafeTemplates.map(row => <li key={row.name}>
            <strong>{row.name}</strong>
            <span>{row.lookbackDays}{t("storeonboardingguidepage.dayLookback") + " "}{row.coverageDays}{t("storeonboardingguidepage.dayCoverageSafetyStock") + " "}{Math.round(row.safetyStockRate * 100)}%</span>
          </li>)}
        </ul>
        <a className="action action-secondary" href={routes.storeSettings(storeId) + '#reorder-settings'}>{t("recommendationsettingspanel.itemRecommendationSettings")}<Icon name="right" size={16} /></a>
      </EntryCard>
    </div>
  </section>
}
