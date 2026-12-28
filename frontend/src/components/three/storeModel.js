/** 하나의 상가 구조에 점포명과 점포별 외관 색을 적용한다. */
export function buildStoreModel(THREE, group, store, resources, cityLayout) {
  const accent = new THREE.Color(store?.accent ?? 0x989fa8)
  const material = color => {
    const value = new THREE.MeshStandardMaterial({ color, roughness: 0.82 })
    resources.push(value)
    return value
  }
  const gray = material(0x9b9b9b)
  const walls = material(accent)
  const trim = material(accent.clone().multiplyScalar(0.64))
  const frame = material(store ? 0x344653 : 0x626972)
  const glass = material(store ? 0x83a9b9 : 0xa3aab2)
  const metal = material(0xaeb8bd)

  function mesh(geometry, surface, x, y, z, name = '') {
    const part = new THREE.Mesh(geometry, surface)
    part.position.set(x, y, z)
    part.name = name
    group.add(part)
    resources.push(geometry)
    return part
  }
  function box(width, height, depth, surface, x, y, z, name) {
    return mesh(new THREE.BoxGeometry(width, height, depth), surface, x, y, z, name)
  }

  box(2.9, 0.16, 2.9, gray, 0, 0.08, 0, 'platform')
  box(2.45, 1.42, 1.65, walls, 0, 0.87, 0, 'walls')
  box(2.58, 0.12, 1.79, trim, 0, 1.64, 0, 'roof')
  box(0.38, 0.12, 0.27, metal, -0.66, 1.76, -0.44)

  box(2.24, 0.86, 0.035, frame, 0, 0.59, 0.83)
  for (const x of [-0.78, -0.29, 0.20]) {
    box(0.45, 0.76, 0.022, glass, x, 0.60, 0.855, 'store-window')
  }
  box(0.59, 0.87, 0.044, frame, 0.77, 0.595, 0.85)
  box(0.50, 0.75, 0.027, glass, 0.77, 0.61, 0.88)
  box(0.035, 0.16, 0.03, metal, 0.93, 0.57, 0.9)

  box(0.038, 0.70, 0.94, frame, 1.23, 0.66, 0)
  box(0.022, 0.61, 0.85, glass, 1.256, 0.66, 0)
  const signHeight = cityLayout && store ? 0.43 : 0.30
  const signY = cityLayout && store ? 1.35 : 1.28
  box(2.55, signHeight, 0.13, cityLayout && store ? frame : trim, 0, signY, 0.855)
  box(2.60, 0.06, 0.29, trim, 0, 1.107, 0.91)

  if (!store) return

  const sign = document.createElement('canvas')
  sign.width = 512
  sign.height = 72
  const lettering = sign.getContext('2d')
  if (lettering) {
    lettering.fillStyle = '#ffffff'
    lettering.font = `${cityLayout ? '800 52' : '700 43'}px system-ui, sans-serif`
    lettering.textAlign = 'center'
    lettering.textBaseline = 'middle'
    lettering.fillText(store.name, 256, 37, 456)
    const texture = new THREE.CanvasTexture(sign)
    texture.colorSpace = THREE.SRGBColorSpace
    const signMaterial = new THREE.MeshBasicMaterial({ map: texture, transparent: true, depthWrite: false })
    resources.push(texture, signMaterial)
    mesh(new THREE.PlaneGeometry(2.34, signHeight), signMaterial, 0, signY, 0.924)
  }

  // 사각 받침대 가장자리의 선택 표시만 피킹에서 제외한다.
  const hitMeshes = [...group.children]
  const selectedSurface = material(0x31a18d)
  const outline = box(3.03, 0.04, 3.03, selectedSurface, 0, 0.01, 0)
  outline.visible = false
  return { hitMeshes, outline, glass }
}
