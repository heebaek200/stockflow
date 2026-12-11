import { onboardingProgress } from './onboardingSteps.js'

/** 응답 경합과 중복 제출을 막기 위해 체크리스트 확인 요청을 직렬화한다. */
export function createOnboardingConfirmationGate() {
  let inFlight = false
  return {
    async run(operation) {
      if (inFlight) return undefined
      inFlight = true
      try {
        return await operation()
      } finally {
        inFlight = false
      }
    },
  }
}

/** 현재 요청 중에는 모든 체크리스트 확인 버튼을 비활성화한다. */
export function onboardingConfirmationButtonState(action, stepCode) {
  return {
    disabled: Boolean(action?.code),
    confirming: action?.code === stepCode,
  }
}

/** 요청 성공 때만 서버 체크리스트를 반영하고, 실패하면 기존 상태와 오류를 보존한다. */
export async function submitOnboardingConfirmation({ stepCode, send, setSteps, setAction }) {
  setAction({ code: stepCode, errorCode: stepCode, error: null })
  try {
    const result = await send(stepCode)
    setSteps(onboardingProgress(result?.steps))
  } catch (error) {
    setAction({ code: stepCode, errorCode: stepCode, error })
  } finally {
    setAction(current => current.code === stepCode ? { ...current, code: null } : current)
  }
}
