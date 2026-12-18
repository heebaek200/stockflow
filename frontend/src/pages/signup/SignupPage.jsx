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
        <h1 className="page-title">가입 완료</h1>
        <StatusMessage kind="success">점주 계정을 만들었습니다.</StatusMessage>
        <a className="text-accent underline" href={routes.login}>로그인으로 이동</a>
      </section>
    )
  }

  return (
    <section className="management-page auth-entry">
      <h1 className="page-title">점주 가입</h1>
      <EntryCard icon="user" heading={signup.step === 'details' ? '가입 정보 입력' : '이메일 확인'}>
        <SignupForm signup={signup} />
        <SocialButtons disabled={signup.pending} />
      </EntryCard>
    </section>
  )
}
