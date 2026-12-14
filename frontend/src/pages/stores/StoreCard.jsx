/** 점포를 선택하거나 명시적으로 열 수 있는 2D 카드다. */
export function StoreCard({ store, selected = false, pending = false, onSelect, onOpen }) {
  return (
    <article className={`flex min-h-36 items-center gap-4 rounded-2xl border bg-white p-5 shadow-sm transition ${selected ? 'border-[#326047] ring-2 ring-[#326047]/20' : 'border-[#dce4dc]'}`}>
      <button
        type="button"
        onClick={onSelect}
        onFocus={onSelect}
        aria-pressed={selected}
        aria-label={`${store.name} 선택`}
        className="group flex min-w-0 flex-1 items-center gap-4 rounded-lg text-left focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#326047]"
      >
        <span aria-hidden="true" className="grid size-14 shrink-0 place-items-center rounded-2xl bg-[#e8f2e8] text-2xl text-[#204d35]">店</span>
        <span className="min-w-0 flex-1">
          <span className="block truncate text-lg font-bold text-[#193c2b]">{store.name}</span>
          <span className="mt-1 block text-sm text-[#5d6f62]">{pending ? '첫 설정 진행 상태 확인 중…' : '점포 선택'}</span>
        </span>
      </button>
      <button
        type="button"
        disabled={pending}
        onClick={onOpen}
        aria-label={`${store.name} 열기`}
        className="shrink-0 rounded-lg border border-[#9bb9a0] px-4 py-2.5 text-sm font-semibold text-[#204d35] hover:bg-[#f5f7f3] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#326047] disabled:cursor-wait disabled:opacity-60"
      >{pending ? '확인 중…' : '열기'}</button>
    </article>
  )
}
