import { currentLanguage } from "../../i18n/index.js"
import { t } from '../../i18n/index.js'
import { formatMetric } from './chartValue.js'

/** 좌표 데이터와 툴팁의 원본 정수를 분리한 월별 막대 차트 설정이다. */
export function monthlyBarOptions({ labels, values, title, unit, currentMonth, palette = {} }) {
  const monthLabel = index => `${labels[index]}${labels[index] === currentMonth ? " " + t("monthlybarchart.aggregating") : ''}`
  return {
    type: 'bar',
    data: {
      labels: labels.map((_, index) => monthLabel(index)),
      datasets: [{ label: title, data: values.map(Number),
        backgroundColor: values.map(value => BigInt(value) < 0n ? palette.negative : palette.bar), maxBarThickness: 18 }],
    },
    plugins: [{
      id: 'zeroMarkers',
      afterDatasetsDraw(chart) {
        const { ctx } = chart
        ctx.save()
        ctx.fillStyle = palette.bar
        chart.getDatasetMeta(0).data.forEach((bar, index) => {
          if (BigInt(values[index]) !== 0n) return
          ctx.beginPath()
          ctx.arc(chart.scales.x.getPixelForValue(0), bar.y, 3, 0, Math.PI * 2)
          ctx.fill()
        })
        ctx.restore()
      },
    }],
    options: {
      indexAxis: 'y', responsive: true, maintainAspectRatio: false, animation: false,
      locale: currentLanguage(), interaction: { mode: 'index', axis: 'y', intersect: false },
      layout: { padding: { left: 4, right: 4 } },
      plugins: {
        legend: { display: false },
        tooltip: { callbacks: {
          title: entries => entries.length ? monthLabel(entries[0].dataIndex) : '',
          label: context => `${title}: ${formatMetric(values[context.dataIndex])} ${unit}`,
        } },
      },
      scales: {
        x: { beginAtZero: true, title: { display: true, text: unit, color: palette.label },
          ticks: { color: palette.label, maxTicksLimit: 4, callback: value => Number.isSafeInteger(value) ? formatMetric(value) : Number(value).toExponential(1) },
          grid: { color: context => context.tick.value === 0 ? palette.label : palette.grid, lineWidth: context => context.tick.value === 0 ? 1.5 : 1 } },
        y: { grid: { display: false }, ticks: { color: palette.label, autoSkip: false } },
      },
    },
  }
}
