/** 문서 와이어프레임의 대시보드 영역을 표시한다. 이 범위에서는 API 데이터를 조회하지 않는다. */
export function StoreDashboardPage({ store }) {
  return (
    <section className="space-y-5">
      <div><p className="mb-2 text-sm font-semibold tracking-wide text-[#53745d]">STOCKFLOW · DASHBOARD</p>
        <h1 className="page-title">{store?.name ?? '점포 대시보드'}</h1></div>
      <section className="panel space-y-4"><h2 className="text-lg font-bold">월별 운영</h2>
        <div className="grid gap-3 sm:grid-cols-2"><label className="grid gap-1 text-sm font-semibold">시작 월<input className="rounded-lg border border-[#c9d6cb] px-3 py-2" type="month" disabled /></label>
          <label className="grid gap-1 text-sm font-semibold">종료 월<input className="rounded-lg border border-[#c9d6cb] px-3 py-2" type="month" disabled /></label></div>
        <p className="text-sm text-[#5d6f62]">표시할 데이터가 없습니다.</p>
      </section>
      <section className="panel space-y-4"><h2 className="text-lg font-bold">재고 회전율</h2>
        <p className="text-sm text-[#5d6f62]">표시할 데이터가 없습니다.</p>
      </section>
      <section className="panel space-y-4"><h2 className="text-lg font-bold">일별 소비 입력 마감 · 점주</h2>
        <label className="grid max-w-xs gap-1 text-sm font-semibold">업무일<input className="rounded-lg border border-[#c9d6cb] px-3 py-2" type="date" disabled /></label>
        <p className="text-sm text-[#5d6f62]">입력 마감 데이터가 없습니다.</p>
      </section>
    </section>
  )
}
