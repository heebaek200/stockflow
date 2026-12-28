import {
  BLOCK_DEPTH, BLOCK_WIDTH, CITY_EDGE, CITY_PLOTS, PLOT_DEPTH, PLOT_WIDTH, ROAD_WIDTH, STORES_PER_BLOCK,
} from './storeCityLayout.js'

/** Builds the roads and scenery shared by the six plots in each city block. */
export function buildStoreCity(THREE, storeCount, resources, addStore) {
  const geometry = new THREE.BoxGeometry(1, 1, 1)
  const surface = color => new THREE.MeshStandardMaterial({ color, roughness: 0.95 })
  const ground = surface(0xb8bfc4)
  const base = surface(0x788a96)
  const road = surface(0x485969)
  const stripe = surface(0xb8c5c7)
  const wall = surface(0x9299a3)
  const roof = surface(0xa6aeb6)
  const unlitWindow = surface(0x65727c)
  const buildingWindow = unlitWindow.clone()
  buildingWindow.emissive.setHex(0xffb14d)
  buildingWindow.emissiveIntensity = 0
  const lawn = surface(0x779961)
  const leaves = surface(0x4e7849)
  const bench = surface(0xa58761)
  const path = surface(0xd0c5ac)
  const water = surface(0x61929d)
  const stone = surface(0x8b8b8b)
  const verge = surface(0x8eab83)
  const unlitLamp = surface(0x969da3)
  const lamp = surface(0xf8e9c3)
  lamp.emissive.setHex(0xffb24e)
  lamp.emissiveIntensity = 0
  const glowCanvas = document.createElement('canvas')
  glowCanvas.width = glowCanvas.height = 64
  const context = glowCanvas.getContext('2d')
  const gradient = context.createRadialGradient(32, 32, 0, 32, 32, 32)
  gradient.addColorStop(0, 'rgba(255, 216, 143, 0.82)')
  gradient.addColorStop(0.42, 'rgba(255, 202, 113, 0.44)')
  gradient.addColorStop(1, 'rgba(255, 202, 113, 0)')
  context.fillStyle = gradient
  context.fillRect(0, 0, 64, 64)
  const glow = new THREE.CanvasTexture(glowCanvas)
  glow.colorSpace = THREE.SRGBColorSpace
  const poolSurface = new THREE.MeshBasicMaterial({ map: glow, transparent: true, depthWrite: false })
  poolSurface.visible = false
  const poolGeometry = new THREE.PlaneGeometry(2.75, 2.6).rotateX(-Math.PI / 2)
  resources.push(geometry, ground, base, road, stripe, wall, roof, buildingWindow, unlitWindow, lawn, leaves, bench, path, water, stone,
    verge, lamp, unlitLamp, glow, poolSurface, poolGeometry)

  function box(parent, material, width, height, depth, x, y, z, name = '') {
    const mesh = new THREE.Mesh(geometry, material)
    mesh.scale.set(width, height, depth)
    mesh.position.set(x, y, z)
    mesh.name = name
    parent.add(mesh)
    return mesh
  }

  function building(parent, x, z, wide, tall, windows = buildingWindow) {
    const width = wide ? 1.6 : 0.95
    const height = tall ? 1.03 : 0.72
    const depth = wide ? 0.82 : 1.12
    box(parent, wall, width, height, depth, x, height / 2, z)
    box(parent, roof, width + 0.08, 0.08, depth + 0.08, x, height, z)
    for (const side of [-1, 1]) {
      box(parent, windows, 0.26, 0.23, 0.02, x + side * width * 0.23, height * 0.62,
        z + depth / 2, 'store-city-window')
    }
  }

  function park(parent, x, z) {
    box(parent, lawn, 1.13, 0.07, 1.45, x, 0.035, z)
    box(parent, bench, 0.13, 0.45, 0.13, x, 0.23, z - 0.32)
    box(parent, leaves, 0.54, 0.55, 0.54, x, 0.61, z - 0.32)
    box(parent, bench, 0.62, 0.14, 0.23, x, 0.12, z + 0.38)
  }

  function lowBuilding(parent, x, z, bays, windows = buildingWindow) {
    const building = new THREE.Group()
    building.name = 'store-city-low-building'
    building.userData.bays = bays
    building.position.set(x, 0, z)
    parent.add(building)
    const width = bays * 1.12
    box(building, wall, width, 0.64, 1.13, 0, 0.34, 0)
    box(building, roof, width + 0.12, 0.1, 1.21, 0, 0.68, 0)
    box(building, wall, width * 0.56, 0.18, 0.64, 0, 0.78, -0.12)
    box(building, roof, width * 0.59, 0.07, 0.71, 0, 0.89, -0.12)
    for (let bay = 0; bay < bays; bay++) {
      const offset = (bay - (bays - 1) / 2) * 1.12
      box(building, windows, 0.73, 0.26, 0.025, offset, 0.38, 0.57, 'store-city-window')
    }
  }

  function gardenStatue(parent, bird) {
    const statue = new THREE.Group()
    statue.name = bird ? 'store-city-bird-statue' : 'store-city-horse-statue'
    statue.rotation.y = -parent.rotation.y
    parent.add(statue)
    box(statue, stone, 0.81, 0.13, 0.58, 0, 0.18, 0)
    box(statue, stone, 0.65, 0.12, 0.44, 0, 0.305, 0)
    if (bird) {
      const figure = new THREE.Group()
      figure.position.y = 0.365
      figure.scale.setScalar(0.7)
      statue.add(figure)
      box(figure, stone, 0.11, 0.19, 0.12, 0, 0.065, 0)
      box(figure, stone, 0.28, 0.18, 0.39, 0, 0.205, 0)
      box(figure, stone, 0.15, 0.15, 0.16, 0, 0.315, 0.17)
      box(figure, stone, 0.09, 0.06, 0.12, 0, 0.285, 0.28)
      for (const side of [-1, 1]) {
        const wing = box(figure, stone, 0.54, 0.06, 0.24, side * 0.34, 0.305, -0.07)
        wing.rotation.z = side * 0.42
      }
      return
    }
    box(statue, stone, 0.55, 0.2, 0.24, 0, 0.59, 0)
    box(statue, stone, 0.16, 0.28, 0.17, 0.21, 0.7, 0).rotation.z = -0.37
    box(statue, stone, 0.24, 0.13, 0.15, 0.32, 0.82, 0).rotation.z = -0.28
    box(statue, stone, 0.07, 0.21, 0.09, -0.29, 0.52, 0).rotation.z = -0.37
    for (const side of [-1, 1]) {
      box(statue, stone, 0.065, 0.18, 0.065, -0.19, 0.46, side * 0.083)
      box(statue, stone, 0.065, 0.18, 0.065, 0.19, 0.46, side * 0.083)
      box(statue, stone, 0.045, 0.095, 0.04, 0.28, 0.91, side * 0.05)
    }
  }

  function garden(parent, x, z, pond, alongPlot = false) {
    const grounds = new THREE.Group()
    grounds.name = alongPlot ? 'store-city-joined-park' : 'store-city-garden'
    grounds.position.set(x, 0, z)
    grounds.rotation.y = alongPlot ? Math.PI / 2 : 0
    parent.add(grounds)
    box(grounds, lawn, 4.1, 0.07, 1.39, 0, 0.035, 0)
    box(grounds, path, 3.72, 0.03, 0.98, 0, 0.08, 0)
    box(grounds, pond ? water : leaves, pond ? 2.5 : 1.84, 0.05, 0.62, 0, 0.1, 0)
    for (const offset of [-1.55, 1.55]) {
      box(grounds, bench, 0.1, 0.23, 0.1, offset, 0.15, -0.24)
      box(grounds, leaves, 0.36, 0.34, 0.36, offset, 0.36, -0.24)
    }
    gardenStatue(grounds, pond)
  }

  function streetlight(parent, x, z, occupied) {
    if (occupied) {
      const pool = new THREE.Mesh(poolGeometry, poolSurface)
      pool.name = 'store-city-lamp-pool'
      pool.position.set(x, 0.052, z)
      parent.add(pool)
    }
    box(parent, road, 0.08, 1.32, 0.08, x, 0.66, z)
    box(parent, occupied ? lamp : unlitLamp, 0.27, 0.09, 0.14, x, 1.3, z, 'store-city-lamp')
  }

  const blocks = Array.from({ length: Math.ceil(storeCount / STORES_PER_BLOCK) }, (_, blockIndex) => {
    const block = new THREE.Group()
    block.name = 'store-city-block'
    const totalWidth = BLOCK_WIDTH + 2 * CITY_EDGE
    const totalDepth = BLOCK_DEPTH + 2 * CITY_EDGE
    box(block, base, totalWidth, 0.24, totalDepth, 0, -0.16, 0)
    const edge = new THREE.Group()
    edge.name = 'store-city-edge'
    block.add(edge)
    box(edge, verge, totalWidth, 0.06, totalDepth, 0, -0.046, 0)
    const side = (BLOCK_WIDTH + CITY_EDGE) / 2
    const end = (BLOCK_DEPTH + CITY_EDGE) / 2
    for (const x of [-side, side]) {
      building(edge, x, -3.3, false, true)
      park(edge, x, 0)
      building(edge, x, 3.3, false, false)
    }
    lowBuilding(edge, -PLOT_WIDTH, -end, 3)
    garden(edge, 0, -end, blockIndex % 2 !== 0)
    lowBuilding(edge, PLOT_WIDTH, -end, 2)
    garden(edge, -PLOT_WIDTH, end, blockIndex % 2 === 0)
    park(edge, 0, end)
    garden(edge, PLOT_WIDTH, end, blockIndex % 2 !== 0)
    box(block, road, BLOCK_WIDTH, 0.04, BLOCK_DEPTH, 0, -0.021, 0, 'store-city-roads')

    for (let x = -BLOCK_WIDTH / 2 + 0.52; x < BLOCK_WIDTH / 2 - 0.32; x += 1.04) {
      box(block, stripe, 0.52, 0.004, 0.045, x, 0, 0)
    }
    const roadCenter = (PLOT_WIDTH + ROAD_WIDTH) / 2
    for (const x of [-roadCenter, roadCenter]) {
      for (let z = 0.78; z < BLOCK_DEPTH / 2 - 0.24; z += 0.93) {
        box(block, stripe, 0.045, 0.004, 0.46, x, 0, z)
        box(block, stripe, 0.045, 0.004, 0.46, x, 0, -z)
      }
    }

    CITY_PLOTS.forEach(({ x, z }, slotIndex) => {
      const plot = new THREE.Group()
      plot.name = 'store-city-plot'
      plot.position.set(x, 0, z)
      box(plot, ground, PLOT_WIDTH, 0.08, PLOT_DEPTH, 0, 0, 0)
      const index = blockIndex * STORES_PER_BLOCK + slotIndex
      const occupied = index < storeCount
      const windows = occupied ? buildingWindow : unlitWindow
      const backParkOnRight = slotIndex % 3 === 0
      const joinLeftParks = !backParkOnRight && index % 4 === 2
      const joinRightParks = backParkOnRight && index % 4 === 0
      if (joinLeftParks) garden(plot, -2.37, -0.68, false, true)
      else if (index % 4 === 2) park(plot, -2.37, 0.6)
      else building(plot, -2.37, 0.55, false, index % 2 === 0, windows)
      if (joinRightParks) garden(plot, 2.36, -0.74, true, true)
      else if (index % 4 === 0) park(plot, 2.36, 0.49)
      else building(plot, 2.36, 0.35, false, index % 3 === 0, windows)
      const backCorners = new THREE.Group()
      backCorners.name = 'store-city-back-corners'
      plot.add(backCorners)
      if (slotIndex % 3 === 0) {
        lowBuilding(backCorners, -1.43, -1.94, 3, windows)
        if (!joinRightParks) park(backCorners, 2.38, -1.98)
      } else if (slotIndex % 3 === 1) {
        if (!joinLeftParks) park(backCorners, -2.38, -1.98)
        lowBuilding(backCorners, 1.62, -1.94, 2, windows)
      } else {
        building(plot, 0.45, -1.64, true, index % 2 !== 0, windows)
        if (!joinLeftParks) park(backCorners, -2.38, -1.98)
        building(backCorners, 2.38, -1.98, false, false, windows)
      }
      streetlight(plot, -3.16, 2.12, occupied)
      streetlight(plot, 3.16, 2.12, occupied)
      addStore(plot, index)
      block.add(plot)
    })
    return block
  })
  return {
    blocks,
    setNight(night) {
      lamp.emissiveIntensity = night ? 1.25 : 0
      buildingWindow.emissiveIntensity = night ? 0.95 : 0
      poolSurface.visible = night
    },
  }
}
