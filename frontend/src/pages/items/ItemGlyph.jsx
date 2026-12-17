import { Icon } from '../../components/ui/Icon.jsx'
import { itemIcon } from './itemDisplay.js'

/** 품목 목록과 재고 업무 이력에서 같은 이름에 같은 아이콘을 사용한다. */
export function ItemGlyph({ name }) {
    return <span className="item-glyph"><Icon name={itemIcon(name)} size={16} /></span>
}
