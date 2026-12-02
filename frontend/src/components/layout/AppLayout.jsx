import { routes } from '../../app/routes.js'

/** 여러 페이지에서 공통으로 쓰는 헤더, 메뉴, 본문 영역을 제공한다. */
export function AppLayout({ children }) {
  return (
    <div className="min-h-screen">
      <header className="border-b border-[#dce4dc] bg-white/80">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-4 px-5 py-5">
          <a className="text-xl font-bold tracking-tight text-[#193c2b]" href={routes.login}>StockFlow</a>
          <nav aria-label="계정 메뉴" className="flex gap-5 text-sm font-medium">
            <a href={routes.login}>로그인</a>
            <a href={routes.signup}>점주 가입</a>
          </nav>
        </div>
      </header>
      <main className="mx-auto max-w-lg px-5 py-12 sm:py-20">{children}</main>
    </div>
  )
}
