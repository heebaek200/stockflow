import { routes } from '../../app/routes.js'
import { skipStoreOnboarding } from './storeOnboardingState.js'

const steps = [
  ['점포 등록', '점포 정보와 선택 상권 정보를 관리합니다.', 'settings'],
  ['품목·단위 등록', '운영할 품목과 기준 단위를 준비합니다.', 'items'],
  ['초기 재고 입력', '현재 점포의 재고 수량을 입력합니다.', 'items'],
  ['발주 설정', '품목별 발주 기준을 설정하고 확인합니다.', 'settings'],
  ['알림 기준 설정', '재고 알림 기준을 설정하고 확인합니다.', 'settings'],
]

/** Issue #33의 첫 설정 안내이며 서버 상태를 변경하지 않는다. */
export function StoreOnboardingGuidePage({ account, storeId }) {
  function skip() {
    skipStoreOnboarding(account.accountId, storeId)
    window.location.assign(routes.storeDashboard(storeId))
  }

  return (
    <section className="space-y-6">
      <div>
        <p className="mb-2 text-sm font-semibold tracking-wide text-[#53745d]">GETTING STARTED</p>
        <h1 className="page-title">첫 설정</h1>
        <p className="mt-2 text-sm text-[#5d6f62]">아래 순서대로 점포 운영을 준비할 수 있습니다.</p>
      </div>
      <ol className="space-y-3">{steps.map(([title, description, screen], index) => (
        <li key={title} className="flex flex-wrap items-start gap-4 rounded-2xl border border-[#dce4dc] bg-white p-5">
          <span className="grid size-9 shrink-0 place-items-center rounded-full bg-[#e8f2e8] font-bold text-[#204d35]">{index + 1}</span>
          <div className="min-w-0 flex-1"><h2 className="font-bold">{title}</h2><p className="mt-1 text-sm text-[#5d6f62]">{description}</p><p className="mt-2 text-xs font-semibold">미완료</p></div>
          <a className="shrink-0 text-sm font-semibold text-[#204d35] underline" href={screen === 'settings' ? routes.storeSettings(storeId) : `/stores/${storeId}/items`}>설정 열기</a>
        </li>
      ))}</ol>
      <div className="flex flex-wrap items-center gap-4">
        <button className="rounded-lg border border-[#9bb9a0] px-4 py-2 text-sm font-semibold text-[#204d35]" onClick={skip}>나중에</button>
        <a className="text-sm font-semibold text-[#204d35] underline" href={routes.storeDashboard(storeId)}>대시보드로 이동</a>
      </div>
    </section>
  )
}
