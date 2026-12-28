import { currentLanguage } from "../../i18n/index.js"
import { localizedNumberFormat } from "../../i18n/format.js"
import { t } from '../../i18n/index.js'
import { formatMetric, previousMonth } from './dashboardState.js'

const compact = localizedNumberFormat({ notation: 'compact', maximumFractionDigits: 1 })

/** 전년 동월을 나란히 그린다. 좌표만 숫자로 바꾸고 툴팁에는 원본 정수를 쓴다. */
export function dashboardBarOptions({ labels, values, previous, title, unit, currentMonth, palette }) {
  const spansYears = labels[0].slice(0, 4) !== labels.at(-1).slice(0, 4)
  const series = previous.some(value => value != null) ? [values, previous] : [values]
  return {
    type: 'bar',
    data: {
      labels: labels.map(month => spansYears ? month.slice(2).replace('-', '.') : Number(month.slice(-2)) + t("dashboardchart.month")),
      datasets: series.map((data, index) => ({
        label: index ? t("dashboardchart.sameMonthLastYear") : t("dashboardchart.queryPeriod"),
        data: data.map(value => value == null ? null : Number(value)),
        backgroundColor: data.map(value => value != null && BigInt(value) < 0n ? palette.negative : index ? palette.previous : palette.bar),
        borderRadius: 4, maxBarThickness: 26, categoryPercentage: 0.72, barPercentage: 0.84,
      })),
    },
    options: {
      responsive: true, maintainAspectRatio: false, animation: false, locale: currentLanguage(),
      interaction: { mode: 'index', intersect: false, axis: 'x' },
      plugins: {
        legend: { display: false },
        tooltip: { callbacks: {
          title: () => title,
          label({ datasetIndex, dataIndex }) {
            const month = datasetIndex ? previousMonth(labels[dataIndex]) : labels[dataIndex]
            const value = series[datasetIndex][dataIndex]
            return `${month}${month === currentMonth ? " " + t("monthlybarchart.aggregating") : ''}  ${formatMetric(value)} ${unit}`
          },
        } },
      },
      scales: {
        x: { border: { display: false }, grid: { display: false }, ticks: { color: palette.label, maxRotation: 0 } },
        y: { beginAtZero: true, border: { display: false, dash: [4, 4] },
          ticks: { color: palette.label, maxTicksLimit: 5, precision: 0, callback: value => compact.format(value) },
          grid: { color: context => context.tick.value === 0 ? palette.label : palette.grid, drawTicks: false } },
      },
    },
  }
}
