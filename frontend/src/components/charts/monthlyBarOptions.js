import { formatMetric } from './chartValue.js'

/** 좌표 데이터와 툴팁의 원본 정수를 분리한 월별 막대 차트 설정이다. */
export function monthlyBarOptions({ labels, values, title, unit, currentMonth }) {
  const monthLabel = index => `${labels[index]}${labels[index] === currentMonth ? ' · 집계 중' : ''}`
  return {
    type: 'bar',
    data: {
      labels: labels.map((_, index) => monthLabel(index)),
      datasets: [{ label: title, data: values.map(Number),
        backgroundColor: values.map(value => BigInt(value) < 0n ? '#b44938' : '#34704d'), maxBarThickness: 18 }],
    },
    plugins: [{
      id: 'zeroMarkers',
      afterDatasetsDraw(chart) {
        const { ctx } = chart
        ctx.save()
        ctx.fillStyle = '#34704d'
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
      locale: 'ko-KR', interaction: { mode: 'index', axis: 'y', intersect: false },
      layout: { padding: { left: 4, right: 4 } },
      plugins: {
        legend: { display: false },
        tooltip: { callbacks: {
          title: entries => entries.length ? monthLabel(entries[0].dataIndex) : '',
          label: context => `${title}: ${formatMetric(values[context.dataIndex])} ${unit}`,
        } },
      },
      scales: {
        x: { beginAtZero: true, title: { display: true, text: unit },
          ticks: { maxTicksLimit: 4, callback: value => Number.isSafeInteger(value) ? formatMetric(value) : Number(value).toExponential(1) },
          grid: { color: context => context.tick.value === 0 ? '#607568' : '#edf0ed', lineWidth: context => context.tick.value === 0 ? 1.5 : 1 } },
        y: { grid: { display: false }, ticks: { autoSkip: false } },
      },
    },
  }
}
