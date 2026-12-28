import assert from 'node:assert/strict'
import test from 'node:test'
import { monthlyBarOptions } from '../src/components/charts/monthlyBarOptions.js'

test('차트의 막대와 기준선·축·눈금에 현재 테마의 팔레트를 사용한다', () => {
  const palette = { bar: '#5bc8b9', negative: '#ffadb4', grid: '#334354', label: '#afc1d4' }
  const chart = monthlyBarOptions({ labels: ['10월', '11월', '12월'], values: [-1, 0, 3], palette })
  assert.deepEqual(chart.data.datasets[0].backgroundColor, [palette.negative, palette.bar, palette.bar])
  const { x, y } = chart.options.scales
  assert.equal(x.grid.color({ tick: { value: 0 } }), palette.label)
  assert.equal(x.grid.color({ tick: { value: 1 } }), palette.grid)
  assert.equal(x.ticks.color, palette.label)
  assert.equal(y.ticks.color, palette.label)
})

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

test('차트 축의 소수 눈금은 과학적 표기 대신 일반 숫자로 표시한다', () => {
  const options = monthlyBarOptions({ labels: ['2026-12'], values: ['0'], title: '실제 발주량', unit: '개' })
  const formatTick = options.options.scales.x.ticks.callback
  assert.equal(formatTick(0), '0')
  assert.equal(formatTick(0.5), '0.5')
  assert.equal(formatTick(1), '1')
})
