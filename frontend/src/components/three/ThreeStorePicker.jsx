import { useEffect, useRef } from 'react'
import { getScenePositions } from './sceneLayout.js'
import './threeStorePicker.css'

const THREE_MODULE = 'https://cdn.jsdelivr.net/npm/three@0.187.0/build/three.module.js'
const ARROW_STEPS = new Map([['ArrowLeft', -1], ['ArrowUp', -1], ['ArrowRight', 1], ['ArrowDown', 1]])
const WASD_DIRECTIONS = new Map([['w', 'ArrowUp'], ['a', 'ArrowLeft'], ['s', 'ArrowDown'], ['d', 'ArrowRight']])

/** Renders store models and reports selection to the page that owns navigation. */
export function ThreeStorePicker({
  stores,
  onSelect,
  onStatus,
  onLifecycle,
  onFocusStore,
  selectable = true,
  focusOnNavigationKeys = false,
  forceUnavailable = false,
  focusedStoreId,
}) {
  const hostRef = useRef(null)
  const focusedStoreIdRef = useRef(focusedStoreId)
  // Keep callback state changes from restarting the renderer and dropping keyboard focus.
  const onSelectRef = useRef(onSelect)
  focusedStoreIdRef.current = focusedStoreId
  onSelectRef.current = onSelect

  useEffect(() => {
    let disposed = false
    let renderer
    let resizeObserver
    let sceneResources = []
    let mountedAt
    const inputListeners = new AbortController()

    function cleanup() {
      const resourceCount = sceneResources.length
      renderer?.setAnimationLoop(null)
      resizeObserver?.disconnect()
      inputListeners.abort()
      sceneResources.forEach(resource => resource.dispose())
      sceneResources = []
      renderer?.dispose()
      renderer?.domElement.remove()
      hostRef.current?.replaceChildren()
      renderer = undefined
      return resourceCount
    }

    async function initialize() {
      if (!stores.length) {
        onStatus?.(false)
        return
      }
      try {
        if (forceUnavailable) throw new Error('WebGL disabled by validation mode')
        const THREE = await import(THREE_MODULE)
        if (disposed || !hostRef.current) return

        const canvas = document.createElement('canvas')
        canvas.className = 'scene-canvas'
        canvas.tabIndex = selectable ? 0 : -1
        canvas.setAttribute('role', selectable ? 'group' : 'img')
        canvas.setAttribute('aria-label', selectable
          ? '3D 점포 선택'
          : `${stores[0].name} 배정 점포의 3D 표시`)
        if (selectable) {
          canvas.setAttribute('aria-describedby', 'store-keyboard-help')
          canvas.setAttribute('aria-keyshortcuts', 'ArrowLeft ArrowRight ArrowUp ArrowDown Home End W A S D Enter Space')
        }

        renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: 'low-power' })
        renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.5))
        renderer.setClearColor(0x000000, 0)
        hostRef.current.append(canvas)
        const focusLabel = document.createElement('span')
        focusLabel.className = 'scene-focus-label'
        focusLabel.hidden = true
        focusLabel.setAttribute('aria-hidden', 'true')
        hostRef.current.append(focusLabel)

        const positions = getScenePositions(stores.length)
        const minX = Math.min(...positions.map(position => position.x))
        const maxX = Math.max(...positions.map(position => position.x))
        const minZ = Math.min(...positions.map(position => position.z))
        const maxZ = Math.max(...positions.map(position => position.z))
        const sceneWidth = Math.max(12, maxX - minX + 4)
        const sceneDepth = Math.max(10, maxZ - minZ + 4)
        const cameraDistance = Math.max(12, sceneWidth * 0.72, sceneDepth * 1.05)
        const modelScale = Math.min(1, 3.2 / Math.sqrt(stores.length))

        const scene = new THREE.Scene()
        const camera = new THREE.PerspectiveCamera(34, 1, 0.1, cameraDistance * 8)
        camera.position.set(0, cameraDistance * 0.52, cameraDistance)
        const overviewCameraPosition = camera.position.clone()
        const overviewLookTarget = new THREE.Vector3(0, 0.7, 0)
        const desiredCameraPosition = overviewCameraPosition.clone()
        const desiredLookTarget = overviewLookTarget.clone()
        let currentLookTarget = overviewLookTarget.clone()
        let cameraFollowsFocus = false
        let overviewFov = camera.fov
        let desiredFov = camera.fov
        scene.add(new THREE.HemisphereLight(0xfff7e8, 0x708276, 2.2))
        const keyLight = new THREE.DirectionalLight(0xffffff, 2.3)
        keyLight.position.set(-3, 7, 4)
        scene.add(keyLight)

        const floorMaterial = new THREE.MeshStandardMaterial({ color: 0xe5ece3, roughness: 0.95 })
        const floorGeometry = new THREE.PlaneGeometry(sceneWidth + 2, sceneDepth + 2)
        const floor = new THREE.Mesh(floorGeometry, floorMaterial)
        floor.rotation.x = -Math.PI / 2
        floor.position.y = -0.1
        scene.add(floor)
        sceneResources.push(floorGeometry, floorMaterial)

        const pickables = []
        const focusRings = new Map()
        const storeGroups = new Map()
        stores.forEach((store, index) => {
          const group = new THREE.Group()
          group.position.set(positions[index].x, 0, positions[index].z)
          group.scale.setScalar(modelScale)
          group.userData.storeId = store.id
          const accent = new THREE.Color(store.accent)
          const platformGeometry = new THREE.CylinderGeometry(1.62, 1.78, 0.28, 6)
          const platformMaterial = new THREE.MeshStandardMaterial({ color: 0x9b9b9b, roughness: 0.72 })
          const platform = new THREE.Mesh(platformGeometry, platformMaterial)
          platform.position.y = 0.05
          group.add(platform)
          sceneResources.push(platformGeometry, platformMaterial)

          const buildingGeometry = new THREE.BoxGeometry(1.35, 1.38, 1.1)
          const buildingMaterial = new THREE.MeshStandardMaterial({ color: accent, roughness: 0.8 })
          const building = new THREE.Mesh(buildingGeometry, buildingMaterial)
          building.position.y = 0.87
          group.add(building)
          sceneResources.push(buildingGeometry, buildingMaterial)

          const roofGeometry = new THREE.ConeGeometry(1.05, 0.8, 4)
          const roofMaterial = new THREE.MeshStandardMaterial({ color: accent.clone().multiplyScalar(0.72), roughness: 0.8 })
          const roof = new THREE.Mesh(roofGeometry, roofMaterial)
          roof.rotation.y = Math.PI / 4
          roof.position.y = 1.94
          group.add(roof)
          sceneResources.push(roofGeometry, roofMaterial)

          const doorGeometry = new THREE.BoxGeometry(0.3, 0.65, 0.06)
          const doorMaterial = new THREE.MeshStandardMaterial({ color: 0x765847, roughness: 0.8 })
          const door = new THREE.Mesh(doorGeometry, doorMaterial)
          door.position.set(0.12, 0.48, 0.58)
          group.add(door)
          sceneResources.push(doorGeometry, doorMaterial)

          const ringGeometry = new THREE.RingGeometry(1.78, 1.98, 32)
          const ringMaterial = new THREE.MeshBasicMaterial({ color: 0x173f2c, side: THREE.DoubleSide })
          const ring = new THREE.Mesh(ringGeometry, ringMaterial)
          ring.rotation.x = -Math.PI / 2
          ring.position.y = 0.22
          ring.visible = false
          group.add(ring)
          focusRings.set(store.id, ring)
          storeGroups.set(store.id, group)
          sceneResources.push(ringGeometry, ringMaterial)

          // The focus ring is decorative and may overlap a neighbor's platform; it must not win raycasting.
          group.traverse(object => { if (object.isMesh && object !== ring) pickables.push(object) })
          scene.add(group)
        })

        function resize() {
          if (!hostRef.current || !renderer) return
          const { width, height } = hostRef.current.getBoundingClientRect()
          if (!width || !height) return
          renderer.setSize(width, height, false)
          camera.aspect = width / height
          overviewFov = camera.aspect > 2 ? 38 : 34
          // 세로로 긴 화면에서도 좌우 끝 점포가 장면 안에 들어오도록 시점을 조정한다.
          const halfHorizontalView = Math.tan(THREE.MathUtils.degToRad(overviewFov / 2)) * camera.aspect
          const distance = Math.max(cameraDistance, (maxX - minX + 4) / (2 * halfHorizontalView) + maxZ)
          overviewCameraPosition.set(0, distance * 0.52, distance)
          camera.far = distance * 8
          if (!cameraFollowsFocus) {
            desiredCameraPosition.copy(overviewCameraPosition)
            camera.position.copy(overviewCameraPosition)
            camera.fov = overviewFov
            desiredFov = overviewFov
          }
          camera.updateProjectionMatrix()
        }
        resizeObserver = new ResizeObserver(resize)
        resizeObserver.observe(hostRef.current)
        resize()

        function pick(event) {
          if (!selectable) return
          const bounds = renderer.domElement.getBoundingClientRect()
          const pointer = new THREE.Vector2(
            ((event.clientX - bounds.left) / bounds.width) * 2 - 1,
            -((event.clientY - bounds.top) / bounds.height) * 2 + 1,
          )
          const raycaster = new THREE.Raycaster()
          raycaster.setFromCamera(pointer, camera)
          const hit = raycaster.intersectObjects(pickables, false)[0]
          if (!hit) return
          let object = hit.object
          while (object && !object.userData.storeId) object = object.parent
          if (object?.userData.storeId) {
            const index = stores.findIndex(store => String(store.id) === String(object.userData.storeId))
            if (index >= 0) {
              // Focus may re-apply the previously selected store; apply the pointer target afterward.
              canvas.focus({ preventScroll: true })
              focusStore(index, true)
            }
          }
        }

        let focusIndex = -1
        function focusStore(index, followCamera = false) {
          focusIndex = Math.max(0, Math.min(index, stores.length - 1))
          const store = stores[focusIndex]
          focusRings.forEach((ring, storeId) => { ring.visible = storeId === store.id })
          focusLabel.textContent = store.name
          focusLabel.hidden = false
          canvas.setAttribute('aria-label', `3D 점포 초점: ${store.name}, 점포 ID ${store.id}`)
          onFocusStore?.(store.id, '3d')
          if (followCamera) {
            const target = storeGroups.get(store.id).getWorldPosition(new THREE.Vector3())
            target.y = 0.95
            desiredLookTarget.copy(target)
            desiredCameraPosition.copy(target).add(new THREE.Vector3(0, 3.1, 5.9))
            desiredFov = 34
            cameraFollowsFocus = true
          }
        }
        function leaveScene() {
          const focusedStore = stores[focusIndex]
          if (focusedStore) {
            canvas.setAttribute('aria-label', `선택된 점포: ${focusedStore.name}, 점포 ID ${focusedStore.id}. 다시 초점을 두고 Enter 또는 Space로 엽니다.`)
          } else {
            canvas.setAttribute('aria-label', '3D 점포 선택')
          }
          desiredCameraPosition.copy(overviewCameraPosition)
          desiredLookTarget.copy(overviewLookTarget)
          desiredFov = overviewFov
          cameraFollowsFocus = false
        }
        function selectedIndex() {
          return stores.findIndex(store => String(store.id) === String(focusedStoreIdRef.current))
        }

        let focusingFromKey = false
        function onKeyDown(event) {
          if (event.defaultPrevented || event.isComposing || event.ctrlKey || event.altKey || event.metaKey) return
          const active = document.activeElement
          const hasSceneFocus = active === canvas
          if (!hasSceneFocus && (!focusOnNavigationKeys || event.shiftKey || (active && !active.matches('body, html, main')))) return

          const key = hasSceneFocus ? WASD_DIRECTIONS.get(event.key.toLowerCase()) ?? event.key : event.key
          if (hasSceneFocus && (key === 'Enter' || key === ' ' || key === 'Spacebar')) {
            event.preventDefault()
            const store = stores[Math.max(0, focusIndex)]
            if (store) onSelectRef.current?.(store.id, 'keyboard')
            return
          }
          let nextIndex
          if (key === 'Home') nextIndex = 0
          else if (key === 'End') nextIndex = stores.length - 1
          else {
            const step = ARROW_STEPS.get(key)
            if (step === undefined) return
            nextIndex = Math.max(0, hasSceneFocus ? focusIndex : selectedIndex()) + step
          }

          if (!hasSceneFocus) {
            // 포커스 이벤트에서 기본 점포를 다시 선택하지 않고 첫 키의 결과만 반영한다.
            focusingFromKey = true
            canvas.focus({ preventScroll: true })
            focusingFromKey = false
            if (document.activeElement !== canvas) return
          }
          event.preventDefault()
          focusStore(nextIndex, true)
        }
        function onFocus() {
          if (focusingFromKey) return
          const index = selectedIndex()
          if (index >= 0) focusStore(index, true)
          else if (focusIndex < 0) focusStore(0)
        }

        if (selectable) {
          const { signal } = inputListeners
          canvas.addEventListener('pointerup', pick, { signal })
          canvas.addEventListener('focus', onFocus, { signal })
          canvas.addEventListener('blur', leaveScene, { signal })
          const keyboardTarget = focusOnNavigationKeys ? window : canvas
          keyboardTarget.addEventListener('keydown', onKeyDown, { signal })
        }

        const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
        let previousFrameTime
        let frameCount = 0
        let fpsWindowStart = performance.now()
        let fpsWindowFrames = 0
        renderer.setAnimationLoop(time => {
          frameCount += 1
          fpsWindowFrames += 1
          if (time - fpsWindowStart >= 1000) {
            window.__validation?.fps?.push(Math.round(fpsWindowFrames * 1000 / (time - fpsWindowStart)))
            fpsWindowStart = time
            fpsWindowFrames = 0
          }
          if (!reducedMotion) scene.rotation.y = Math.sin(time * 0.00025) * 0.055
          const elapsed = previousFrameTime == null ? 16 : Math.max(0, time - previousFrameTime)
          previousFrameTime = time
          const ease = reducedMotion ? 1 : 1 - Math.exp(-elapsed / 140)
          camera.position.lerp(desiredCameraPosition, ease)
          currentLookTarget.lerp(desiredLookTarget, ease)
          if (Math.abs(camera.fov - desiredFov) > 0.01) {
            camera.fov += (desiredFov - camera.fov) * ease
            camera.updateProjectionMatrix()
          }
          camera.lookAt(currentLookTarget)
          renderer.render(scene, camera)
          if (!focusLabel.hidden) {
            const focusedStore = stores[focusIndex]
            const labelPosition = storeGroups.get(focusedStore.id).getWorldPosition(new THREE.Vector3())
            labelPosition.y += 2.55 * modelScale
            labelPosition.project(camera)
            const frameWidth = renderer.domElement.clientWidth
            const frameHeight = renderer.domElement.clientHeight
            const halfLabelWidth = focusLabel.offsetWidth / 2
            const labelX = (labelPosition.x * 0.5 + 0.5) * frameWidth
            const labelY = (-labelPosition.y * 0.5 + 0.5) * frameHeight
            focusLabel.style.left = `${Math.max(halfLabelWidth + 8, Math.min(frameWidth - halfLabelWidth - 8, labelX))}px`
            focusLabel.style.top = `${Math.max(focusLabel.offsetHeight + 8, Math.min(frameHeight - 8, labelY))}px`
          }
          if (frameCount === 1 && window.__validation) {
            window.__validation.firstFrameMs = Math.round(performance.now() - window.__validation.appStartMs)
            window.__validation.readyAt = performance.now()
          }
        })
        onStatus?.(true)
        mountedAt = performance.now()
        window.__validation?.lifecycle?.push({ event: 'mounted', at: mountedAt })
        onLifecycle?.({ event: 'mounted', at: mountedAt })
      } catch (error) {
        if (!disposed) {
          console.warn('Three.js store picker unavailable; keeping the accessible fallback.', error)
          onStatus?.(false)
          if (window.__validation) window.__validation.webglError = String(error)
        }
        cleanup()
      }
    }

    void initialize()
    return () => {
      disposed = true
      const resourceCount = cleanup()
      if (mountedAt != null) {
        const disposedAt = performance.now()
        window.__validation?.lifecycle?.push({ event: 'disposed', at: disposedAt, resourceCount })
        onLifecycle?.({ event: 'disposed', at: disposedAt, resourceCount })
      }
    }
  }, [forceUnavailable, focusOnNavigationKeys, onFocusStore, onLifecycle, onStatus, selectable, stores])

  return <div className="scene-frame" ref={hostRef} />
}
