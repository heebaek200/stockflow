import { useRef, useState } from 'react'
import { FormError } from '../../components/forms/FormError.jsx'
import { Icon } from '../../components/ui/Icon.jsx'

/** 카드 선택은 3D 초점만 바꾼다. 열기는 점포별 첫 설정 상태 확인을 거친다. */
export function StoreCard({ store, selected = false, pending = false, locked = false, onSelect, onOpen,
  onDelete, deleting, deletionError }) {
  return <article className="store-choice" data-selected={selected}>
    <button type="button" onClick={onSelect} onFocus={onSelect} disabled={locked}
      aria-pressed={selected} aria-label={`${store.name} 선택`} className="store-choice-name">
      <span className="item-glyph"><Icon name="store" size={20} /></span>
      <span className="min-w-0">
        <strong>{store.name}</strong>
        <span className="mt-1 block text-xs text-muted">{deleting ? '삭제 중…' : pending ? '첫 설정 확인 중…' : selected ? '선택됨' : '점포 선택'}</span>
      </span>
    </button>
    <button type="button" disabled={pending || locked} onClick={onOpen} aria-label={`${store.name} 열기`}
      className="action action-secondary">열기<Icon name="right" size={15} /></button>
    {store.deletable === true && <StoreActions name={store.name} locked={locked} onDelete={onDelete} />}
    {deletionError && <div className="basis-full pb-3 pl-3"><FormError error={deletionError} /></div>}
  </article>
}

/** 점포 선택과 독립적으로 더보기를 열고 확인창을 닫으면 더보기 버튼으로 돌아간다. */
function StoreActions({ name, locked, onDelete }) {
  const [open, setOpen] = useState(false)
  const trigger = useRef(null)
  function close() {
    setOpen(false)
    trigger.current.focus()
  }
  return <div className="store-choice-more relative shrink-0"
    onBlur={event => { if (!event.currentTarget.contains(event.relatedTarget)) setOpen(false) }}
    onKeyDown={event => { if (event.key === 'Escape' && open) close() }}>
    <button type="button" ref={trigger} disabled={locked} aria-label={`${name} 더보기`} aria-expanded={open}
      className="grid size-10 place-items-center rounded-control text-xl font-bold text-muted hover:bg-canvas hover:text-ink"
      onClick={event => { event.currentTarget.focus(); setOpen(!open) }}>⋮</button>
    {open && <div className="absolute right-0 top-full z-10 rounded-control border border-line bg-surface p-1 shadow-md">
      <button type="button" disabled={locked}
        className="flex min-h-10 items-center gap-2 whitespace-nowrap rounded-control px-3 text-sm font-semibold text-danger hover:bg-danger-soft"
        onMouseDown={event => event.preventDefault()}
        onClick={() => { close(); onDelete() }}>
        <Icon name="trash" size={16} />점포 삭제
      </button>
    </div>}
  </div>
}
