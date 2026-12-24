import { useEffect, useState } from 'react'
import { recoverSocial, startSocial } from '../../auth/session.js'
import { useRequestState } from '../../hooks/useRequestState.js'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { SocialButtons } from '../../components/forms/SocialButtons.jsx'
import { SocialEmailForm } from './SocialEmailForm.jsx'

/** 다른 탭의 인증 변경·업무 요청을 막는 동안 진행 상태와 명시적인 중단 복구를 제공한다. */
export function SocialAuthPanel({ auth }) {
  const { social } = auth
  const [now, setNow] = useState(Date.now)
  const action = useRequestState()
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])
  const expired = now >= social.expiresAt || social.phase === 'expired'
  const submitting = ['completing', 'recovering'].includes(social.phase)
  const email = social.owned && !expired && ['email', 'completing'].includes(social.phase)
  const recovering = social.phase === 'recoverable'
  async function restart(provider) {
    await recoverSocial(social.id)
    await startSocial(provider)
  }
  return <section className="management-page auth-entry">
    <h1 className="page-title">점주 소셜 인증</h1>
    <div className="panel">
      <StatusMessage warning={expired} traceId={auth.socialExpirationTraceId}>{expired ? '소셜 인증 시간이 만료되었습니다. 로그인 상태를 복구하거나 인증을 다시 시작해 주세요.'
        : recovering ? '로그인 상태를 확인하지 못했습니다. 다시 확인해 주세요.'
          : submitting ? '소셜 인증 결과와 로그인 상태를 확인하는 중입니다.'
            : '소셜 인증이 진행 중입니다. 완료할 때까지 다른 탭의 인증 변경과 업무 요청을 일시 중지합니다.'}</StatusMessage>
      {!social.owned && <StatusMessage>인증을 시작한 탭에서 계속해 주세요. 해당 탭을 닫았다면 여기서 로그인 상태를 복구할 수 있습니다.</StatusMessage>}
      {email && <SocialEmailForm key={social.id} id={social.id} disabled={submitting || action.pending} />}
      <FormError error={auth.error || action.error} />
      <Button secondary disabled={action.pending} onClick={() => action.run(() => recoverSocial(social.id))}>
        중단하고 로그인 상태 복구
      </Button>
      <p className="text-sm">인증을 중단했다면 제공자 화면도 닫아 주세요. 다시 시작하기 전에 현재 쿠키의 로그인 상태를 확인합니다.</p>
      <SocialButtons disabled={action.pending} onStart={restart} />
    </div>
  </section>
}
