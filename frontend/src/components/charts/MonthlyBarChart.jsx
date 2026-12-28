import { t } from '../../i18n/index.js'
import { useTranslation } from 'react-i18next'
import { useEffect, useId, useRef } from 'react'
import { Chart, BarController, BarElement, CategoryScale, LinearScale, Tooltip } from 'chart.js'
import { monthlyBarOptions } from './monthlyBarOptions.js'
import { formatMetric } from './chartValue.js'
import { useTheme } from '../ui/theme.js'

Chart.register(BarController, BarElement, CategoryScale, LinearScale, Tooltip)

/** 월별 차트는 조회값을 유지한 채 테마가 바뀌면 새 팔레트로 그린다. */
export function MonthlyCanvas({ labels, values, previous, title, unit, currentMonth, options = monthlyBarOptions }) {
  const { i18n } = useTranslation()
  const canvas = useRef(null)
  const theme = useTheme()
  useEffect(() => {
    // 캔버스를 지원하지 않는 환경에서도 원본 수치와 상세 표는 제공한다.
    if (!window.CanvasRenderingContext2D) return
    const styles = window.getComputedStyle(canvas.current)
    const color = name => styles.getPropertyValue('--color-' + name).trim()
    const palette = { bar: color('plot'), previous: color('plot-previous'), negative: color('danger'), label: color('muted'), grid: color('line') }
    const chart = new Chart(canvas.current, options({ labels, values, previous, title, unit, currentMonth, palette }))
    return () => chart.destroy()
  }, [labels, values, previous, title, unit, currentMonth, theme, options, i18n.language])
  return <>
    <canvas ref={canvas} role="img" aria-label={`${title} (${unit})`} />
    <ul className="sr-only">{labels.map((label, index) => <li key={label}>
      {label}{label === currentMonth ? " " + t("monthlybarchart.aggregating") : ''} {formatMetric(values[index])} {unit}
      {previous?.[index] != null && <>{" " + t("monthlybarchart.sameMonthLastYear") + " "}{formatMetric(previous[index])} {unit}</>}
    </li>)}</ul>
  </>
}

/** 단일 지표의 월별 막대와 원본 수치를 표시한다. */
export function MonthlyBarChart({ labels, values, title, unit, currentMonth }) {
  const captionId = useId()

  return <figure className="min-w-0 space-y-2 rounded-lg border border-line p-3" aria-labelledby={captionId}>
    <figcaption id={captionId} className="break-words font-semibold">{title} ({unit})</figcaption>
    <div className="relative min-w-0" style={{ height: Math.max(180, labels.length * 40 + 60) }}>
      <MonthlyCanvas labels={labels} values={values} title={title} unit={unit} currentMonth={currentMonth} />
    </div>
    <p className="text-xs text-muted">{t("monthlybarchart.theVerticalBaselineIsZeroHoverOrTouchA")}</p>
    {values.some(value => !Number.isSafeInteger(Number(value))) && <p className="text-xs text-muted">{t("monthlybarchart.axisTicksAndCoordinatesForLargeIntegersAreApproximate")}</p>}
  </figure>
}
