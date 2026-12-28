import { t } from '../../i18n/index.js'
import { DetailDialog } from '../../components/ui/DetailDialog.jsx'
import { ItemGlyph } from './ItemGlyph.jsx'

/** 상세·등록·수정을 한 창에서 전환하고 편집 시 품목명에 포커스를 둔다. */
export function ItemDialog({ name, editor, ...props }) {
    const title = editor ? (editor === 'create' ? t("itemdialog.addItem") : t("itemdialog.editItem")) : name ?? t("itemdialog.itemDetails")
    return <DetailDialog {...props} title={title} icon={!editor && name && <ItemGlyph name={name} />}
        focusSelector={editor ? 'input[name="name"]' : 'h2'} fallbackSelector='input[name="term"], [data-turnover-kind]' />
}
