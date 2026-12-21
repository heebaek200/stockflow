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
    {confirmation.confirming ? '확인 중…' : '설정 확인 완료'}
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
      <h1 className="page-title">첫 설정</h1>
      {ready && <a className="management-link" href={routes.storeDashboard(storeId)}>대시보드로 이동<Icon name="right" size={16} /></a>}
    </header>
    {(entitlementState === 'NOT_PURCHASED' || expired) && <div className="onboarding-notice">
      <div>
        <h2 className="font-bold">{expired ? '이용권이 만료되어 설정 변경이 제한됩니다' : '설정을 마치고 운영을 시작하세요'}</h2>
        <p className="management-hint">{expired ? '이용권을 재결제한 후 첫 설정을 변경할 수 있습니다.'
          : '첫 결제 전에는 점포 설정과 결제를 이용할 수 있습니다. 운영 기록과 새 추천은 이용권 결제 후 사용할 수 있습니다.'}</p>
      </div>
      <a className="action action-primary" href={routes.billing}>{expired ? '이용권 재결제' : '이용권 결제'}</a>
    </div>}

    <div className="onboarding-grid">
      <EntryCard heading="시작 체크리스트" icon="checklist" tools={ready && <span className="management-count">{completedCount}/{steps.length} 완료</span>}>
        {loading && <StatusMessage kind="loading">설정 진행 상태를 불러오는 중입니다.</StatusMessage>}
        {!loading && loadError && <>
          <FormError error={loadError} />
          <p className="management-hint">완료 상태를 확인하지 못했습니다. 기존 설정은 그대로 보존됩니다.</p>
          <Button secondary onClick={() => setReloadKey(value => value + 1)}>다시 불러오기</Button>
        </>}
        {ready && <>
          <progress aria-label="첫 설정 진행률" max={steps.length} value={completedCount} />
          <ol className="setup-steps">
            {steps.map((step, index) => {
              const complete = Boolean(step.completedAt)
              return <li key={step.code}>
                <span className="step-symbol" data-complete={complete} aria-label={complete ? '완료' : `${index + 1}단계`}>
                  {complete ? <Icon name="check" /> : index + 1}
                </span>
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <h3 className="font-bold">{step.title}</h3>
                    <span className={complete ? 'text-xs text-accent' : 'text-xs text-muted'} role="status">{complete ? '완료' : '입력 필요'}</span>
                  </div>
                  <p className="management-hint">{step.description}</p>
                  {action.errorCode === step.code && action.error && <FormError error={action.error} />}
                </div>
                {!complete && <div className="step-tools">
                  <a className="management-link" href={step.href(storeId)}>설정 열기<Icon name="right" size={15} /></a>
                  <StoreOnboardingConfirmationButton account={account} step={step} action={action} onConfirm={confirm} />
                </div>}
              </li>
            })}
          </ol>
          {completedCount === steps.length && <StatusMessage kind="success">첫 설정을 모두 완료했습니다. 점포 대시보드에서 운영 현황을 확인할 수 있습니다.</StatusMessage>}
        </>}
      </EntryCard>
      <EntryCard heading="카페 운영 템플릿" icon="coffee">
        <p className="management-hint">점포 설정에서 품목별 보관 유형에 맞는 발주 추천 기본값을 적용하고 조정할 수 있습니다.</p>
        <ul className="template-list">
          {cafeTemplates.map(row => <li key={row.name}>
            <strong>{row.name}</strong>
            <span>{row.lookbackDays}일 참조 · {row.coverageDays}일 커버 · 안전재고 {Math.round(row.safetyStockRate * 100)}%</span>
          </li>)}
        </ul>
        <a className="action action-secondary" href={routes.storeSettings(storeId) + '#reorder-settings'}>품목 추천 설정<Icon name="right" size={16} /></a>
      </EntryCard>
    </div>
  </section>
}
