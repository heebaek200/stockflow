import { t } from '../../i18n/index.js'
import { Icon } from '../../components/ui/Icon.jsx'

/** 카드 선택은 3D 초점만 바꾼다. 열기는 점포별 첫 설정 상태 확인을 거친다. */
export function StoreCard({ store, selected = false, pending = false, locked = false, onSelect, onOpen }) {
  return <article className="store-choice" data-selected={selected}>
    <button type="button" onClick={onSelect} onFocus={onSelect} disabled={locked}
      aria-pressed={selected} aria-label={t("storecard.select", { v0: store.name })} className="store-choice-name">
      <span className="item-glyph"><Icon name="store" size={20} /></span>
      <span className="min-w-0">
        <strong>{store.name}</strong>
        <span className="mt-1 block text-xs text-muted">{pending ? t("storecard.checkingInitialSetup") : selected ? t("storecard.selected") : t("layoutnavigation.selectStore")}</span>
      </span>
    </button>
    <button type="button" disabled={pending || locked} onClick={onOpen} aria-label={t("storecard.open", { v0: store.name })}
      className="action action-secondary">{t("storecard.openContext928")}<Icon name="right" size={15} /></button>
  </article>
}
