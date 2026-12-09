import { routes } from '../../app/routes.js'
import { StatusMessage } from '../ui/StatusMessage.jsx'

function menuItems(account) {
  if (!account) {
    return [
      { href: routes.login, label: '로그인' },
      { href: routes.signup, label: '점주 가입' },
    ]
  }

  const items = [{ href: routes.account, label: '내 계정' }]
  if (account.role === 'OWNER') {
    // 만료 또는 미구매 상태에서도 점주는 기존 내역과 결제·환불 화면에 접근한다.
    items.push({ href: routes.billing, label: '이용권 결제·환불' })
  }
  return items
}

/** 현재 계정에 허용된 등록 화면만 공통 헤더와 탐색 메뉴에 표시한다. */
export function AppLayout({ children, account }) {
  const items = menuItems(account)
  const expiredStaff = account?.role === 'STAFF' && !account.entitlementActive

  return (
    <div className="min-h-screen">
      <header className="border-b border-[#dce4dc] bg-white/80">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-4 px-5 py-5">
          <a className="text-xl font-bold tracking-tight text-[#193c2b]" href={routes.login}>
            StockFlow
          </a>
          <nav aria-label={account ? '계정 메뉴' : '공개 메뉴'} className="flex gap-5 text-sm font-medium">
            {items.map((item) => (
              <a key={item.href} href={item.href}>
                {item.label}
              </a>
            ))}
          </nav>
        </div>
      </header>

      <main className="mx-auto max-w-lg px-5 py-12 sm:py-20">
        {expiredStaff && (
          <div className="mb-5">
            <StatusMessage error>
              이용권이 만료되어 점포 업무 메뉴를 사용할 수 없습니다.
            </StatusMessage>
          </div>
        )}
        {children}
      </main>
    </div>
  )
}
