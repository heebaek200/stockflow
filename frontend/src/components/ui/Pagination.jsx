import { t } from '../../i18n/index.js'
import { Button } from './Button.jsx'
import { pageInfo } from '../../utils/pagination.js'

/** 같은 이동 범위를 사용하면서 화면에 맞는 버튼과 현재 페이지 문구를 표시한다. */
export function Pagination({
  result, page = result?.page, onPage, label, className, disabled, always = false,
  previousLabel = t("pagination.previous"), nextLabel = t("pagination.next"), renderPage,
  container: Container = 'nav', control: Control = Button,
}) {
  const info = result && pageInfo({ ...result, page })
  const hasPrevious = Boolean(page > 0)
  if (!always && !hasPrevious && !info?.hasNext) return null

  return <Container className={className} aria-label={label} role={Container === 'div' ? 'group' : undefined}>
    <Control secondary disabled={disabled || !hasPrevious} onClick={() => onPage(page - 1)}>{previousLabel}</Control>
    {renderPage({ ...info, page })}
    <Control secondary disabled={disabled || !info?.hasNext} onClick={() => onPage(page + 1)}>{nextLabel}</Control>
  </Container>
}
