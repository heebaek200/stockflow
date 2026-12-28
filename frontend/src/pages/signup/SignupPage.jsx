import { t } from '../../i18n/index.js'
import { EntryCard } from '../inventory/EntryLayout.jsx'
import { routes } from '../../app/routes.js'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { SignupForm } from './SignupForm.jsx'
import { useSignup } from './useSignup.js'
import { SocialButtons } from '../../components/forms/SocialButtons.jsx'

/** 가입 진행 상태에 따라 입력 폼이나 가입 완료 화면을 표시한다. */
export function SignupPage() {
  const signup = useSignup()

  if (signup.complete) {
    return (
      <section className="management-page">
        <h1 className="page-title">{t("signuppage.signupCompleted")}</h1>
        <StatusMessage kind="success">{t("signuppage.ownerAccountCreated")}</StatusMessage>
        <a className="text-accent underline" href={routes.login}>{t("signuppage.goToSignIn")}</a>
      </section>
    )
  }

  return (
    <section className="management-page auth-entry">
      <h1 className="page-title">{t("layoutnavigation.ownerSignup")}</h1>
      <EntryCard icon="user" heading={signup.step === 'details' ? t("signuppage.enterSignupInformation") : t("signuppage.verifyEmail")}>
        <SignupForm signup={signup} />
        <SocialButtons disabled={signup.pending} />
      </EntryCard>
    </section>
  )
}
