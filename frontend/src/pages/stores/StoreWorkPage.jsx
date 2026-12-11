/** 대시보드 조회 권한이 없는 점원이 업무 기능을 시작하는 화면이다. */
export function StoreWorkPage({ account }) {
  return (
    <section className="space-y-5">
      <div>
        <p className="mb-2 text-sm font-semibold tracking-wide text-[#53745d]">STAFF WORKSPACE</p>
        <h1 className="page-title">점원 업무</h1>
        <p className="mt-2 text-sm text-[#5d6f62]">{account?.displayName ?? '점원'}님, 배정된 점포의 업무를 시작할 수 있습니다.</p>
      </div>
      <div className="rounded-2xl border border-[#dce4dc] bg-white p-5">
        <h2 className="font-bold">업무 메뉴</h2>
        <p className="mt-2 text-sm text-[#5d6f62]">재고 입력 화면은 점포 메뉴에서 선택할 수 있습니다. 메뉴가 보이지 않으면 점주에게 권한을 확인해 주세요.</p>
      </div>
    </section>
  )
}
