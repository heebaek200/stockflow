const COLUMNS = 3
const ROWS = 2
export const STORES_PER_BLOCK = COLUMNS * ROWS

export const PLOT_WIDTH = 6.9
export const PLOT_DEPTH = 5.6
export const ROAD_WIDTH = 0.85
export const BLOCK_WIDTH = COLUMNS * PLOT_WIDTH + (COLUMNS - 1) * ROAD_WIDTH
export const BLOCK_DEPTH = ROWS * PLOT_DEPTH + ROAD_WIDTH
export const CITY_EDGE = 1.55
export const OVERVIEW_ELEVATION = Math.PI / 4

/** Returns the same six plots in reading order, including unoccupied plots. */
export const CITY_PLOTS = Array.from({ length: STORES_PER_BLOCK }, (_, index) => ({
  x: (index % COLUMNS - 1) * (PLOT_WIDTH + ROAD_WIDTH),
  z: (Math.floor(index / COLUMNS) - 0.5) * (PLOT_DEPTH + ROAD_WIDTH),
}))

/** Fits one city block, including its outer scenery, at any viewport aspect. */
export function getStoreCityLayout(aspect) {
  const width = BLOCK_WIDTH + 2 * CITY_EDGE
  const depth = BLOCK_DEPTH + 2 * CITY_EDGE
  const height = 1.08 * Math.max(width / aspect, depth * Math.sin(OVERVIEW_ELEVATION) + 2)
  return { width, depth, height }
}
