import { t } from '../../i18n/index.js'
import { startSocial } from '../../auth/session.js'
import { useRequestState } from '../../hooks/useRequestState.js'
import { Button } from '../ui/Button.jsx'
import { FormError } from './FormError.jsx'

/** 로그인과 가입 화면에서 동일한 두 제공자의 브라우저 인증을 시작한다. */
export function SocialButtons({ disabled = false, onStart = startSocial }) {
  const action = useRequestState()
  return <div className="space-y-3">
    <div className="social-buttons" role="group" aria-label={t("socialbuttons.ownerSocialAuthentication")}>
      <Button secondary disabled={disabled || action.pending} onClick={() => action.run(() => onStart('google'))}>{t("socialbuttons.signInWithGoogle")}</Button>
      <Button secondary disabled={disabled || action.pending} onClick={() => action.run(() => onStart('naver'))}>{t("socialbuttons.signInWithNaver")}</Button>
    </div>
    <FormError error={action.error} />
  </div>
}
