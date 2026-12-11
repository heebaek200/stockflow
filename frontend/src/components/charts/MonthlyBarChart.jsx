import { useEffect, useId, useRef } from 'react'
import { Chart, BarController, BarElement, CategoryScale, LinearScale, Tooltip } from 'chart.js'
import { monthlyBarOptions } from './monthlyBarOptions.js'
import { formatMetric } from './chartValue.js'

Chart.register(BarController, BarElement, CategoryScale, LinearScale, Tooltip)

/** 대시보드와 추천 화면에서 재사용할 수 있는 단일 지표 월별 막대 차트다. */
export function MonthlyBarChart({ labels, values, title, unit, currentMonth }) {
  const canvas = useRef(null)
  const captionId = useId()
  useEffect(() => {
    const chart = new Chart(canvas.current, monthlyBarOptions({ labels, values, title, unit, currentMonth }))
    return () => chart.destroy()
  }, [labels, values, title, unit, currentMonth])

  return <figure className="min-w-0 space-y-2 rounded-lg border border-[#dce4dc] p-3" aria-labelledby={captionId}>
    <figcaption id={captionId} className="break-words font-semibold">{title} ({unit})</figcaption>
    <div className="relative min-w-0" style={{ height: Math.max(180, labels.length * 40 + 60) }}>
      <canvas ref={canvas} role="img" aria-label={`${title} (${unit})`} />
    </div>
    <ul className="sr-only">{labels.map((label, index) => <li key={label}>
      {label}{label === currentMonth ? ' · 집계 중' : ''}: {formatMetric(values[index])} {unit}
    </li>)}</ul>
    <p className="text-xs text-[#5d6f62]">세로 기준선은 0입니다. 막대에 마우스를 올리거나 터치하면 수치를 확인할 수 있습니다.</p>
    {values.some(value => !Number.isSafeInteger(Number(value))) && <p className="text-xs text-[#5d6f62]">
      큰 정수의 축 눈금과 좌표는 근삿값입니다. 정확한 값은 툴팁과 상세 표에서 확인하세요.
    </p>}
  </figure>
}
