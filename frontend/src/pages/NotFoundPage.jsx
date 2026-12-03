import { routes } from '../app/routes.js'
import { StatusMessage } from '../components/ui/StatusMessage.jsx'

/** 정의되지 않은 경로에서 오류 안내와 로그인 화면으로 돌아가는 링크를 표시한다. */
export function NotFoundPage() {
  return (
    <section className="space-y-5">
      <StatusMessage error>화면을 찾을 수 없습니다.</StatusMessage>
      <a className="text-[#204d35] underline" href={routes.login}>로그인으로 이동</a>
    </section>
  )
}
