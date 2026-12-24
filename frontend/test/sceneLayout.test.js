import assert from 'node:assert/strict'
import test from 'node:test'
import { getScenePositions } from '../src/components/three/sceneLayout.js'

test('점포 수에 맞춰 건물을 겹치지 않는 중앙 정렬 격자에 배치한다', () => {
  assert.deepEqual(getScenePositions(0), [])
  const expectedRowSizes = [
    [1, [1]],
    [2, [2]],
    [3, [2, 1]],
    [12, [4, 4, 4]],
    [50, [8, 8, 8, 8, 8, 8, 2]],
  ]
  for (const [count, rowSizes] of expectedRowSizes) {
    const positions = getScenePositions(count)
    assert.equal(positions.length, count)

    const rows = Map.groupBy(positions, position => position.z)
    const rowCoordinates = [...rows.keys()]
    assert.deepEqual([...rows.values()].map(row => row.length), rowSizes)
    assert.equal(rowCoordinates[0] + rowCoordinates.at(-1), 0)
    for (let index = 1; index < rowCoordinates.length; index++) {
      assert.ok(rowCoordinates[index] - rowCoordinates[index - 1] > 3.03)
    }

    for (const row of rows.values()) {
      assert.equal(row[0].x + row.at(-1).x, 0)
      for (let index = 1; index < row.length; index++) {
        assert.ok(row[index].x - row[index - 1].x > 3.03)
      }
    }
  }
})
