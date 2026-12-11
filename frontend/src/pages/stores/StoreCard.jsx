/** 점포 기본 정보를 표시하고 해당 점포의 서버 상태를 확인하는 선택 카드다. */
export function StoreCard({ store, onSelect, pending = false, disabled = false }) {
  return (
    <button
      type="button"
      disabled={disabled}
      aria-busy={pending}
      onClick={onSelect}
      className="group flex min-h-36 w-full items-center gap-4 rounded-2xl border border-[#dce4dc] bg-white p-5 text-left shadow-sm transition hover:-translate-y-0.5 hover:border-[#7e9b85] hover:shadow-md focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#326047] disabled:cursor-wait disabled:opacity-70"
      aria-label={`${store.name} 선택`}
    >
      <span aria-hidden="true" className="grid size-14 shrink-0 place-items-center rounded-2xl bg-[#e8f2e8] text-2xl text-[#204d35]">店</span>
      <span className="min-w-0 flex-1">
        <span className="block truncate text-lg font-bold text-[#193c2b]">{store.name}</span>
        <span className="mt-1 block text-sm text-[#5d6f62]">{pending ? '첫 설정 진행 상태 확인 중…' : '점포 관리 및 업무 보기'}</span>
      </span>
      <span aria-hidden="true" className="text-xl text-[#53745d] transition group-hover:translate-x-1">→</span>
    </button>
  )
}
