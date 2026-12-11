import assert from 'node:assert/strict'
import test from 'node:test'
import { monthlyBarOptions } from '../src/components/charts/monthlyBarOptions.js'

test('Chart.js 좌표만 숫자로 변환하고 툴팁은 64비트 원본과 현재 월을 표시한다', () => {
  const values = ['9223372036854775807', '-9223372036854775808', 0]
  const options = monthlyBarOptions({ labels: ['2026-10', '2026-11', '2026-12'], values, title: '판매', unit: 'EA', currentMonth: '2026-12' })
  assert.equal(options.type, 'bar')
  assert.deepEqual(options.data.datasets[0].data, values.map(Number))
  assert.equal(options.options.plugins.tooltip.callbacks.label({ dataIndex: 0 }), '판매: 9,223,372,036,854,775,807 EA')
  assert.equal(options.options.plugins.tooltip.callbacks.label({ dataIndex: 1 }), '판매: -9,223,372,036,854,775,808 EA')
  assert.equal(options.options.plugins.tooltip.callbacks.label({ dataIndex: 2 }), '판매: 0 EA')
  assert.equal(options.options.plugins.tooltip.callbacks.title([{ dataIndex: 2 }]), '2026-12 · 집계 중')
  assert.deepEqual(values, ['9223372036854775807', '-9223372036854775808', 0])
  assert.equal(options.options.scales.x.beginAtZero, true)
  assert.equal(options.options.responsive, true)
})
