import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { ItemGlyph } from './ItemGlyph.jsx'

/** 상세·등록·수정을 한 창에서 전환하고 편집 시 품목명에 포커스를 둔다. */
export function ItemDialog({ name, editor, ...props }) {
    const title = editor ? (editor === 'create' ? '품목 등록' : '품목 수정') : name ?? '품목 상세'
    return <DetailDialog {...props} title={title} icon={!editor && name && <ItemGlyph name={name} />}
        focusSelector={editor ? 'input[name="name"]' : 'h2'} fallbackSelector='[aria-label="품목명 검색"], [aria-label="회전율 품목 유형"]' />
}
