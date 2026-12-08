/** 점포 기본 정보를 표시하고 해당 점포 화면으로 이동하는 2D 카드다. */
export function StoreCard({ store, href, onSelect }) {
  return (
    <a
      href={href}
      onClick={onSelect}
      className="group flex min-h-36 items-center gap-4 rounded-2xl border border-[#dce4dc] bg-white p-5 shadow-sm transition hover:-translate-y-0.5 hover:border-[#7e9b85] hover:shadow-md focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#326047]"
      aria-label={`${store.name} 선택`}
    >
      <span aria-hidden="true" className="grid size-14 shrink-0 place-items-center rounded-2xl bg-[#e8f2e8] text-2xl text-[#204d35]">店</span>
      <span className="min-w-0 flex-1">
        <span className="block truncate text-lg font-bold text-[#193c2b]">{store.name}</span>
        <span className="mt-1 block text-sm text-[#5d6f62]">점포 관리 및 업무 보기</span>
      </span>
      <span aria-hidden="true" className="text-xl text-[#53745d] transition group-hover:translate-x-1">→</span>
    </a>
  )
}
