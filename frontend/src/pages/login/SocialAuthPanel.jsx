import { t } from '../../i18n/index.js'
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
    <h1 className="page-title">{t("socialbuttons.ownerSocialAuthentication")}</h1>
    <div className="panel">
      <StatusMessage>{expired ? t("session.socialAuthenticationExpiredRestoreYourLoginStateOrRestart")
        : recovering ? t("socialauthpanel.unableToVerifyLoginStatusPleaseCheckAgain")
          : submitting ? t("socialauthpanel.checkingSocialAuthenticationAndLoginStatus")
            : t("socialauthpanel.socialAuthenticationIsInProgressAuthenticationChangesAndWork")}</StatusMessage>
      {!social.owned && <StatusMessage>{t("socialauthpanel.continueInTheTabWhereAuthenticationStartedIfIt")}</StatusMessage>}
      {email && <SocialEmailForm key={social.id} id={social.id} disabled={submitting || action.pending} />}
      <FormError error={auth.error || action.error} />
      <Button secondary disabled={action.pending} onClick={() => action.run(() => recoverSocial(social.id))}>{t("socialauthpanel.stopAndRestoreLoginStatus")}</Button>
      <p className="text-sm">{t("socialauthpanel.ifYouStoppedAuthenticationCloseTheProviderPageToo")}</p>
      <SocialButtons disabled={action.pending} onStart={restart} />
    </div>
  </section>
}
