import { useCallback, useEffect, useRef, useState } from 'react'
import { routes } from '../../app/routes.js'
import { confirmStoreOnboardingStep, getStoreOnboarding } from '../../api/storeApi.js'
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
  const [steps, setSteps] = useState([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState()
  const [action, setAction] = useState({ code: null, errorCode: null, error: null })
  const [reloadKey, setReloadKey] = useState(0)
  const confirmationGate = useRef(null)
  if (!confirmationGate.current) confirmationGate.current = createOnboardingConfirmationGate()
  const entitlementState = account?.ownerContext?.entitlementState
  const completedCount = steps.filter(step => step.completedAt).length

  const load = useCallback(async signal => {
    setLoading(true)
    setLoadError(undefined)
    try {
      const result = await getStoreOnboarding(storeId, { signal })
      if (!signal.aborted) setSteps(onboardingProgress(result?.steps))
    } catch (error) {
      if (!signal.aborted) setLoadError(error)
    } finally {
      if (!signal.aborted) setLoading(false)
    }
  }, [storeId])

  useEffect(() => {
    const controller = new AbortController()
    void load(controller.signal)
    return () => controller.abort()
  }, [load, reloadKey])

  async function confirm(stepCode) {
    return confirmationGate.current.run(() => submitOnboardingConfirmation({
      stepCode,
      send: code => confirmStoreOnboardingStep(storeId, code),
      setSteps,
      setAction,
    }))
  }

  return (
    <section className="space-y-6">
      <div>
        <p className="mb-2 text-sm font-semibold tracking-wide text-[#53745d]">GETTING STARTED</p>
        <h1 className="page-title">첫 설정</h1>
        <p className="mt-2 text-sm text-[#5d6f62]">서버에 저장된 진행 상태를 확인하고 남은 설정을 이어서 진행하세요.</p>
      </div>

      {entitlementState === 'NOT_PURCHASED' && <div className="rounded-2xl border border-[#dce4dc] bg-white p-5">
        <h2 className="font-bold">설정을 마치고 운영을 시작하세요</h2>
        <p className="mt-1 text-sm text-[#5d6f62]">첫 결제 전에는 점포 설정과 결제를 이용할 수 있습니다. 운영 기록과 새 추천은 이용권 결제 후 사용할 수 있습니다.</p>
        <a className="mt-3 inline-flex rounded-lg bg-[#204d35] px-4 py-2 text-sm font-semibold text-white" href={routes.billing}>이용권 결제</a>
      </div>}
      {entitlementState === 'INACTIVE' && <div className="rounded-2xl border border-[#dce4dc] bg-white p-5">
        <h2 className="font-bold">이용권이 만료되어 설정 변경이 제한됩니다</h2>
        <p className="mt-1 text-sm text-[#5d6f62]">이용권을 재결제한 후 첫 설정을 변경할 수 있습니다.</p>
        <a className="mt-3 inline-flex rounded-lg bg-[#204d35] px-4 py-2 text-sm font-semibold text-white" href={routes.billing}>이용권 재결제</a>
      </div>}

      <section className="rounded-2xl border border-[#dce4dc] bg-white p-5" aria-labelledby="cafe-template-title">
        <h2 id="cafe-template-title" className="font-bold">카페 운영 템플릿</h2>
        <p className="mt-1 text-sm text-[#5d6f62]">품목별 보관 유형에 맞는 발주 추천 기본값을 적용하고, 점포 설정에서 조정할 수 있습니다.</p>
        <ul className="mt-3 grid gap-2 text-sm sm:grid-cols-3">
          <li className="rounded-lg bg-[#f5f7f3] p-3"><strong className="block">초신선·고회전</strong><span>28일 참조 · 3일 커버 · 안전재고 25%</span></li>
          <li className="rounded-lg bg-[#f5f7f3] p-3"><strong className="block">중기 보관</strong><span>28일 참조 · 7일 커버 · 안전재고 40%</span></li>
          <li className="rounded-lg bg-[#f5f7f3] p-3"><strong className="block">장기 보관·부자재</strong><span>56일 참조 · 14일 커버 · 안전재고 75%</span></li>
        </ul>
      </section>

      <div className="flex items-center justify-between gap-3">
        <h2 className="text-lg font-bold">시작 체크리스트</h2>
        {!loading && !loadError && <span className="text-sm text-[#5d6f62]">{completedCount}/{steps.length} 완료</span>}
      </div>
      {loading && <StatusMessage>설정 진행 상태를 불러오는 중입니다.</StatusMessage>}
      {!loading && loadError && <div className="space-y-3"><FormError error={loadError} />
        <p className="text-sm text-[#5d6f62]">완료 상태를 확인하지 못했습니다. 기존 설정은 그대로 보존됩니다.</p>
        <Button secondary onClick={() => setReloadKey(value => value + 1)}>다시 불러오기</Button>
      </div>}
      {!loading && !loadError && <ol className="space-y-3">
        {steps.map((step, index) => {
          const complete = Boolean(step.completedAt)
          return <li key={step.code} className="flex flex-wrap items-start gap-4 rounded-2xl border border-[#dce4dc] bg-white p-5">
            <span className={`grid size-9 shrink-0 place-items-center rounded-full font-bold ${complete ? 'bg-[#204d35] text-white' : 'bg-[#e8f2e8] text-[#204d35]'}`} aria-label={complete ? '완료' : `${index + 1}단계`}>
              {complete ? '✓' : index + 1}
            </span>
            <div className="min-w-0 flex-1"><h3 className="font-bold">{step.title}</h3><p className="mt-1 text-sm text-[#5d6f62]">{step.description}</p>
              <p className="mt-2 text-xs font-semibold" role="status">{complete ? '완료' : '입력 필요'}</p>
              {action.errorCode === step.code && action.error && <FormError error={action.error} />}
            </div>
            <div className="flex flex-wrap items-center gap-3">
              {!complete && <a className="text-sm font-semibold text-[#204d35] underline" href={step.href(storeId)}>설정 열기</a>}
              <StoreOnboardingConfirmationButton account={account} step={step} action={action} onConfirm={confirm} />
            </div>
          </li>
        })}
      </ol>}
      {!loading && !loadError && completedCount === steps.length && <StatusMessage>첫 설정을 모두 완료했습니다. 점포 대시보드에서 운영 현황을 확인할 수 있습니다.</StatusMessage>}
      {!loading && !loadError && <a className="text-sm font-semibold text-[#204d35] underline" href={routes.storeDashboard(storeId)}>대시보드로 이동</a>}
    </section>
  )
}
