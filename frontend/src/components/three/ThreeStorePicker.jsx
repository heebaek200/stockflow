import { useEffect, useRef } from 'react'
import { getScenePositions } from './sceneLayout.js'
import { buildStoreCity } from './storeCity.js'
import { getStoreCityLayout, OVERVIEW_ELEVATION, PLOT_WIDTH, ROAD_WIDTH, STORES_PER_BLOCK } from './storeCityLayout.js'
import { buildStoreModel } from './storeModel.js'
import { Icon } from '../ui/Icon.jsx'
import './threeStorePicker.css'

const THREE_MODULE = 'https://cdn.jsdelivr.net/npm/three@0.187.0/build/three.module.js'
const ARROW_STEPS = new Map([['ArrowLeft', -1], ['ArrowUp', -1], ['ArrowRight', 1], ['ArrowDown', 1]])
const WASD_DIRECTIONS = new Map([['w', 'ArrowUp'], ['a', 'ArrowLeft'], ['s', 'ArrowDown'], ['d', 'ArrowRight']])
const SWIPE_DISTANCE = 44
const TAP_DISTANCE = 12

function navigationIndex(key, index, count) {
  if (key === 'Home') return 0
  if (key === 'End') return count - 1
  const step = ARROW_STEPS.get(WASD_DIRECTIONS.get(key.toLowerCase()) ?? key)
  if (step !== undefined) return Math.max(0, Math.min(Math.max(0, index) + step, count - 1))
}

function canTakeKeyboardFocus() {
  return document.activeElement?.matches('body, html, main') ?? true
}

/** Renders store models and reports selection to the page that owns navigation. */
export function ThreeStorePicker({
  stores,
  onSelect,
  onStatus,
  onLifecycle,
  onFocusStore,
  onOverview,
  selectable = true,
  cityLayout = false,
  focusOnNavigationKeys = false,
  forceUnavailable = false,
  focusedStoreId,
  selectionLocked = false,
  focusPanel,
}) {
  const hostRef = useRef(null)
  const overviewButtonRef = useRef(null)
  const blockControlsRef = useRef(null)
  const storeControlsRef = useRef(null)
  const leaveCityRef = useRef(null)
  const syncCityStateRef = useRef(null)
  const focusedStoreIdRef = useRef(focusedStoreId)
  const selectionLockedRef = useRef(selectionLocked)
  const hasFocusPanel = Boolean(focusPanel)
  const hasFocusPanelRef = useRef(hasFocusPanel)
  // Keep callback state changes from restarting the renderer and dropping keyboard focus.
  const onSelectRef = useRef(onSelect)
  focusedStoreIdRef.current = focusedStoreId
  selectionLockedRef.current = selectionLocked
  hasFocusPanelRef.current = hasFocusPanel
  onSelectRef.current = onSelect

  useEffect(() => {
    let disposed = false
    let renderer
    let resizeObserver
    let sceneResources = []
    let mountedAt
    let focusTimer
    let handleSceneKey
    let focusAfterLoading = false
    let blockTransition
    const overviewButton = overviewButtonRef.current
    const blockControls = blockControlsRef.current
    const storeControls = storeControlsRef.current
    const [previousStore, nextStore] = storeControls?.children ?? []
    const inputListeners = new AbortController()

    function selectedIndex() {
      return stores.findIndex(store => String(store.id) === String(focusedStoreIdRef.current))
    }

    function selectStore(store) {
      focusedStoreIdRef.current = store?.id
      onFocusStore?.(store?.id)
    }

    function onKeyDown(event) {
      if (event.defaultPrevented || event.isComposing || event.ctrlKey || event.altKey || event.metaKey) return
      if (handleSceneKey) {
        handleSceneKey(event)
        return
      }
      if (selectionLockedRef.current || event.shiftKey || !canTakeKeyboardFocus()) return
      const index = navigationIndex(event.key, selectedIndex(), stores.length)
      if (index === undefined) return
      event.preventDefault()
      focusAfterLoading = true
      selectStore(stores[index])
    }

    function cleanup() {
      const resourceCount = sceneResources.length
      renderer?.setAnimationLoop(null)
      resizeObserver?.disconnect()
      clearTimeout(focusTimer)
      inputListeners.abort()
      if (overviewButton) overviewButton.hidden = true
      if (blockControls) blockControls.hidden = true
      if (storeControls) storeControls.hidden = true
      syncCityStateRef.current = null
      leaveCityRef.current = null
      blockTransition?.cancel()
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
          canvas.setAttribute('aria-keyshortcuts', 'ArrowLeft ArrowRight ArrowUp ArrowDown Home End W A S D Enter Space Escape')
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

        const positions = cityLayout ? [] : getScenePositions(stores.length)
        const minX = Math.min(0, ...positions.map(position => position.x))
        const maxX = Math.max(0, ...positions.map(position => position.x))
        const minZ = Math.min(0, ...positions.map(position => position.z))
        const maxZ = Math.max(0, ...positions.map(position => position.z))
        const sceneWidth = maxX - minX + 4.0
        const sceneDepth = maxZ - minZ + 4.0
        const modelScale = cityLayout ? 1 : Math.min(1, 3.2 / Math.sqrt(stores.length))

        const scene = new THREE.Scene()
        const camera = new THREE.OrthographicCamera(-1, 1, 1, -1, 0.1, 64)
        const overviewOffset = new THREE.Vector3(10, 10, 10)
        const frontOffset = new THREE.Vector3(1.25, 2.1, 7)
        const currentOffset = overviewOffset.clone()
        const overviewLookTarget = new THREE.Vector3((minX + maxX) / 2, 0.55, (minZ + maxZ) / 2)
        const desiredLookTarget = overviewLookTarget.clone()
        const currentLookTarget = overviewLookTarget.clone()
        let cameraFollowsFocus = false
        let focusIndex = -1
        let aspect = 1
        let overviewHeight = 1
        let frontHeight = 1
        let currentHeight = 1
        const fillLight = new THREE.HemisphereLight(0xf4f8ff, 0x83919b, 1.65)
        const keyLight = new THREE.DirectionalLight(0xffffff, 1.55)
        keyLight.position.set(-3, 7, 4)
        scene.add(fillLight, keyLight)

        const hitMeshesByBlock = [[]]
        let activeBlock = 0
        const focusOutlines = new Map()
        const storeGroups = new Map()
        const overviewNames = []
        function addStore(parent, index, { x, y = 0, z }) {
          const store = stores[index]
          const group = new THREE.Group()
          group.name = store ? 'store-model' : 'vacant-store-model'
          group.position.set(x, y, z)
          group.scale.setScalar(modelScale)
          parent.add(group)
          const model = buildStoreModel(THREE, group, store, sceneResources, cityLayout)
          if (store) {
            group.userData.storeId = store.id
            focusOutlines.set(store.id, model.outline)
            storeGroups.set(store.id, group)
            const block = cityLayout ? Math.floor(index / STORES_PER_BLOCK) : 0
            hitMeshesByBlock[block] ??= []
            hitMeshesByBlock[block].push(...model.hitMeshes)
            if (cityLayout) {
              const name = document.createElement('span')
              name.className = 'scene-store-name'
              name.textContent = store.name
              name.setAttribute('aria-hidden', 'true')
              name.hidden = true
              hostRef.current.append(name)
              overviewNames.push({ group, name, glass: model.glass, block })
            }
          }
        }

        let city
        if (cityLayout) {
          city = buildStoreCity(THREE, stores.length, sceneResources,
            (plot, index) => addStore(plot, index, { x: 0, y: 0.04, z: 0.62 }))
          scene.add(city.blocks[activeBlock])
          function updateLighting() {
            const night = document.documentElement.dataset.theme === 'dark'
            city.setNight(night)
            fillLight.color.setHex(night ? 0xc1d9ff : 0xf4f8ff)
            fillLight.intensity = night ? 1.4 : 1.65
            keyLight.intensity = night ? 0.92 : 1.55
            for (const { glass } of overviewNames) {
              glass.emissive.setHex(0xffb756)
              glass.emissiveIntensity = night ? 1.25 : 0
            }
          }
          updateLighting()
          window.addEventListener('stockflow:theme', updateLighting, { signal: inputListeners.signal })
        } else {
          const floorMaterial = new THREE.MeshStandardMaterial({ color: 0xaab7c0, roughness: 0.95 })
          const floorGeometry = new THREE.BoxGeometry(sceneWidth, 0.20, sceneDepth)
          const floor = new THREE.Mesh(floorGeometry, floorMaterial)
          floor.position.set(overviewLookTarget.x, -0.12, overviewLookTarget.z)
          scene.add(floor)
          sceneResources.push(floorGeometry, floorMaterial)
          stores.forEach((_, index) => addStore(scene, index, positions[index]))
        }

        function updateProjection() {
          camera.top = currentHeight / 2
          camera.bottom = -camera.top
          camera.right = camera.top * aspect
          camera.left = -camera.right
          camera.updateProjectionMatrix()
        }
        function resize() {
          if (!hostRef.current || !renderer) return
          const { width, height } = hostRef.current.getBoundingClientRect()
          if (!width || !height) return
          renderer.setSize(width, height, false)
          aspect = width / height
          if (cityLayout) {
            const layout = getStoreCityLayout(aspect)
            overviewHeight = layout.height
            hostRef.current.style.setProperty('--scene-name-width', `${(PLOT_WIDTH + ROAD_WIDTH) * height / overviewHeight - 8}px`)
            const distance = Math.hypot(layout.width, layout.depth)
            overviewOffset.set(0, distance * Math.sin(OVERVIEW_ELEVATION), distance * Math.cos(OVERVIEW_ELEVATION))
            camera.far = distance * 3
            if (cameraFollowsFocus) frameSelectedStore()
            else currentOffset.copy(overviewOffset)
            updateViewControls()
          } else {
            const span = sceneWidth + sceneDepth
            overviewHeight = Math.max(span / Math.sqrt(2) / aspect, span / Math.sqrt(6) + 0.7) * 1.08
          }
          frontHeight = Math.max(3.65, 3.45 / aspect)
          currentHeight = cameraFollowsFocus ? frontHeight : overviewHeight
          updateProjection()
        }
        resizeObserver = new ResizeObserver(resize)
        resizeObserver.observe(hostRef.current)
        resize()

        function pick(event) {
          if (!selectable || selectionLockedRef.current) return
          const bounds = renderer.domElement.getBoundingClientRect()
          const pointer = new THREE.Vector2(
            ((event.clientX - bounds.left) / bounds.width) * 2 - 1,
            -((event.clientY - bounds.top) / bounds.height) * 2 + 1,
          )
          const raycaster = new THREE.Raycaster()
          raycaster.setFromCamera(pointer, camera)
          const hit = raycaster.intersectObjects(hitMeshesByBlock[activeBlock], false)[0]
          if (!hit) return
          let object = hit.object
          while (object && !object.userData.storeId) object = object.parent
          if (object?.userData.storeId) {
            const index = stores.findIndex(store => String(store.id) === String(object.userData.storeId))
            if (index >= 0) {
              focusCanvas()
              focusStore(index, 'immediate')
            }
          }
        }

        const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
        const [previousBlock, blockNumber, nextBlock] = blockControls?.children ?? []
        function updateBlockControls() {
          if (!city || city.blocks.length < 2 || !blockControls) return
          blockControls.hidden = false
          previousBlock.disabled = selectionLockedRef.current || activeBlock === 0
          nextBlock.disabled = selectionLockedRef.current || activeBlock === city.blocks.length - 1
          blockNumber.textContent = `${activeBlock + 1} / ${city.blocks.length} 판`
        }
        function switchCityBlock(block, stayZoomed = false) {
          if (!city || block === activeBlock) return
          const direction = Math.sign(block - activeBlock)
          scene.remove(city.blocks[activeBlock])
          activeBlock = block
          scene.add(city.blocks[activeBlock])
          for (const { name } of overviewNames) name.hidden = true
          if (!stayZoomed) {
            showOverview()
            currentLookTarget.copy(overviewLookTarget)
            currentOffset.copy(overviewOffset)
            currentHeight = overviewHeight
            updateProjection()
          }
          updateBlockControls()
          blockTransition?.cancel()
          if (!reducedMotion) {
            blockTransition = hostRef.current.animate([
              { opacity: 0, transform: `translateX(${direction * 32}px)` },
              { opacity: 1, transform: 'translateX(0)' },
            ], { duration: 220, easing: 'ease-out' })
          }
        }
        function frameSelectedStore() {
          const store = stores[focusIndex]
          storeGroups.get(store.id).getWorldPosition(desiredLookTarget)
          desiredLookTarget.y = 0.83
          cameraFollowsFocus = true
          updateViewControls()
        }
        function updateViewControls() {
          if (overviewButton) overviewButton.hidden = !(cameraFollowsFocus || hasFocusPanelRef.current)
          if (!storeControls) return
          canvas.toggleAttribute('data-zoomed', cameraFollowsFocus)
          storeControls.hidden = !cameraFollowsFocus || stores.length < 2
          previousStore.disabled = selectionLockedRef.current || focusIndex <= 0
          nextStore.disabled = selectionLockedRef.current || focusIndex >= stores.length - 1
        }
        function focusStore(index, framing, notify = true) {
          clearTimeout(focusTimer)
          focusIndex = Math.max(0, Math.min(index, stores.length - 1))
          const block = Math.floor(focusIndex / STORES_PER_BLOCK)
          const changedBlock = block !== activeBlock
          switchCityBlock(block, cameraFollowsFocus)
          const store = stores[focusIndex]
          focusOutlines.forEach((outline, storeId) => { outline.visible = storeId === store.id })
          for (const { group, name } of overviewNames) {
            name.toggleAttribute('data-selected', group.userData.storeId === store.id)
          }
          focusLabel.textContent = store.name
          focusLabel.hidden = false
          canvas.setAttribute('aria-label', `3D 점포 초점: ${store.name}, 점포 ID ${store.id}`)
          if (notify) selectStore(store)
          // 정면 보기에서는 현재 각도와 배율을 유지한 채 다음 점포로 평행 이동한다.
          if (cameraFollowsFocus || framing === 'immediate') {
            frameSelectedStore()
            if (city && changedBlock) currentLookTarget.copy(desiredLookTarget)
          } else if (framing === 'settle') focusTimer = setTimeout(frameSelectedStore, 700)
        }
        function showOverview() {
          clearTimeout(focusTimer)
          desiredLookTarget.copy(overviewLookTarget)
          cameraFollowsFocus = false
          updateViewControls()
        }
        function returnToOverview() {
          showOverview()
          onOverview?.()
        }
        function leaveScene() {
          const focusedStore = stores[focusIndex]
          if (focusedStore) {
            canvas.setAttribute('aria-label', `선택된 점포: ${focusedStore.name}, 점포 ID ${focusedStore.id}. 다시 초점을 두고 Enter 또는 Space로 엽니다.`)
          } else {
            canvas.setAttribute('aria-label', '3D 점포 선택')
          }
          showOverview()
        }
        let transferringFocus = false
        function focusCanvas() {
          transferringFocus = true
          canvas.focus({ preventScroll: true })
          transferringFocus = false
        }

        function moveFocusedStore(step) {
          if (!cameraFollowsFocus || selectionLockedRef.current) return
          const nextIndex = focusIndex + step
          if (nextIndex < 0 || nextIndex >= stores.length) return
          focusCanvas()
          focusStore(nextIndex, 'immediate')
        }

        function registerStoreControl(button, step, signal) {
          let press
          let handledTap = false
          button.addEventListener('pointerdown', event => {
            handledTap = false
            if (event.pointerType === 'touch' && event.isPrimary) {
              press = { id: event.pointerId, x: event.clientX, y: event.clientY }
            }
          }, { signal })
          button.addEventListener('pointerup', event => {
            if (press?.id !== event.pointerId) return
            const distance = Math.hypot(event.clientX - press.x, event.clientY - press.y)
            press = undefined
            if (distance > TAP_DISTANCE) return
            // Chrome can omit the synthesized click immediately after a swipe.
            handledTap = true
            moveFocusedStore(step)
          }, { signal })
          button.addEventListener('pointercancel', () => { press = undefined }, { signal })
          button.addEventListener('click', event => {
            if (!handledTap || event.detail === 0) moveFocusedStore(step)
            handledTap = false
          }, { signal })
        }

        function registerCityPointerInput(signal) {
          let press
          const clearPress = event => {
            if (press?.id === event.pointerId) press = undefined
          }
          canvas.addEventListener('pointerdown', event => {
            if (!event.isPrimary || event.button !== 0 || selectionLockedRef.current) return
            // 모델이나 스와이프로 점포를 선택했을 때만 캔버스로 초점을 옮긴다.
            event.preventDefault()
            press = { id: event.pointerId, x: event.clientX, y: event.clientY, zoomed: cameraFollowsFocus }
            canvas.setPointerCapture(event.pointerId)
          }, { signal })
          canvas.addEventListener('pointerup', event => {
            if (press?.id !== event.pointerId) return
            const { x, y, zoomed } = press
            clearPress(event)
            if (selectionLockedRef.current || zoomed !== cameraFollowsFocus) return
            const dx = event.clientX - x
            const dy = event.clientY - y
            if (zoomed && Math.abs(dx) >= SWIPE_DISTANCE && Math.abs(dx) > Math.abs(dy) * 1.25) {
              moveFocusedStore(dx < 0 ? 1 : -1)
            } else if (!zoomed && Math.hypot(dx, dy) <= TAP_DISTANCE) {
              pick(event)
            }
          }, { signal })
          canvas.addEventListener('pointercancel', clearPress, { signal })
          canvas.addEventListener('lostpointercapture', clearPress, { signal })
        }

        function onSceneKeyDown(event) {
          const hasSceneFocus = document.activeElement === canvas
          if (!hasSceneFocus && (!focusOnNavigationKeys || event.shiftKey || !canTakeKeyboardFocus())) return

          const { key } = event
          if (hasSceneFocus && key === 'Escape') {
            event.preventDefault()
            returnToOverview()
            return
          }
          if (hasSceneFocus && (key === 'Enter' || key === ' ' || key === 'Spacebar')) {
            event.preventDefault()
            if (selectionLockedRef.current) return
            const store = stores[focusIndex]
            if (store) onSelectRef.current?.(store.id, 'keyboard')
            return
          }
          const index = hasSceneFocus ? focusIndex : selectedIndex()
          const startIndex = index < 0 && activeBlock > 0 ? activeBlock * STORES_PER_BLOCK : index
          const nextIndex = navigationIndex(key, startIndex, stores.length)
          if (nextIndex === undefined) return
          if (selectionLockedRef.current) {
            if (hasSceneFocus) event.preventDefault()
            return
          }

          if (!hasSceneFocus) {
            // 포커스 이벤트에서 기본 점포를 다시 선택하지 않고 첫 키의 결과만 반영한다.
            focusCanvas()
            if (document.activeElement !== canvas) return
          }
          event.preventDefault()
          focusStore(nextIndex, 'settle')
        }
        function onFocus() {
          if (transferringFocus || selectionLockedRef.current) return
          const index = selectedIndex()
          if (index >= 0) focusStore(index, 'settle')
          else if (focusIndex < 0) focusStore(activeBlock * STORES_PER_BLOCK)
        }

        if (selectable) {
          const { signal } = inputListeners
          if (cityLayout) {
            updateBlockControls()
            function turnBlock(direction) {
              if (selectionLockedRef.current) return
              const block = activeBlock + direction
              if (block < 0 || block >= city.blocks.length) return
              focusCanvas()
              focusIndex = -1
              focusOutlines.forEach(outline => { outline.visible = false })
              for (const { name } of overviewNames) name.removeAttribute('data-selected')
              focusLabel.hidden = true
              canvas.setAttribute('aria-label', '3D 점포 선택')
              switchCityBlock(block)
              selectStore()
            }
            previousBlock?.addEventListener('click', () => turnBlock(-1), { signal })
            nextBlock?.addEventListener('click', () => turnBlock(1), { signal })
            registerStoreControl(previousStore, -1, signal)
            registerStoreControl(nextStore, 1, signal)
            leaveCityRef.current = leaveScene
            syncCityStateRef.current = () => {
              const index = selectedIndex()
              if (index >= 0 && index !== focusIndex) focusStore(index, undefined, false)
              updateBlockControls()
              updateViewControls()
            }
            registerCityPointerInput(signal)
          } else {
            canvas.addEventListener('pointerup', pick, { signal })
            canvas.addEventListener('blur', event => {
              if (event.relatedTarget !== overviewButton) leaveScene()
            }, { signal })
            overviewButton.addEventListener('blur', event => {
              if (event.relatedTarget !== canvas) showOverview()
            }, { signal })
          }
          canvas.addEventListener('focus', onFocus, { signal })
          overviewButton.addEventListener('click', () => {
            focusCanvas()
            returnToOverview()
          }, { signal })
          handleSceneKey = onSceneKeyDown
          if (!focusOnNavigationKeys) canvas.addEventListener('keydown', onKeyDown, { signal })
          const takeFocus = focusAfterLoading && canTakeKeyboardFocus()
          if (takeFocus) focusCanvas()
          const index = selectedIndex()
          if (index >= 0) focusStore(index, takeFocus ? 'settle' : undefined, false)
        }

        let previousFrameTime
        let frameCount = 0
        let fpsWindowStart = performance.now()
        let fpsWindowFrames = 0
        const namePosition = new THREE.Vector3()
        renderer.setAnimationLoop(time => {
          frameCount += 1
          fpsWindowFrames += 1
          if (time - fpsWindowStart >= 1000) {
            window.__validation?.fps?.push(Math.round(fpsWindowFrames * 1000 / (time - fpsWindowStart)))
            fpsWindowStart = time
            fpsWindowFrames = 0
          }
          const elapsed = previousFrameTime == null ? 16 : Math.max(0, time - previousFrameTime)
          previousFrameTime = time
          const ease = reducedMotion ? 1 : 1 - Math.exp(-elapsed / 140)
          currentOffset.lerp(cameraFollowsFocus ? frontOffset : overviewOffset, ease)
          currentLookTarget.lerp(desiredLookTarget, ease)
          const desiredHeight = cameraFollowsFocus ? frontHeight : overviewHeight
          if (Math.abs(currentHeight - desiredHeight) > 0.001) {
            currentHeight += (desiredHeight - currentHeight) * ease
            updateProjection()
          }
          camera.position.copy(currentLookTarget).add(currentOffset)
          camera.lookAt(currentLookTarget)
          renderer.render(scene, camera)
          const showCityNames = !cameraFollowsFocus && Math.abs(currentHeight - overviewHeight) < 0.05
          const frameWidth = canvas.clientWidth
          const frameHeight = canvas.clientHeight
          for (const { group, name, block } of overviewNames) {
            name.hidden = !showCityNames || block !== activeBlock
            if (name.hidden) continue
            group.getWorldPosition(namePosition)
            namePosition.y += 1.82
            namePosition.project(camera)
            name.style.left = `${(namePosition.x + 1) * frameWidth / 2}px`
            name.style.top = `${(1 - namePosition.y) * frameHeight / 2}px`
          }
          if (!focusLabel.hidden) {
            focusLabel.style.visibility = showCityNames && cityLayout ? 'hidden' : ''
            const focusedStore = stores[focusIndex]
            const labelPosition = storeGroups.get(focusedStore.id).getWorldPosition(new THREE.Vector3())
            labelPosition.y += 2.07 * modelScale
            labelPosition.project(camera)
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

    if (selectable && focusOnNavigationKeys && stores.length) {
      window.addEventListener('keydown', onKeyDown, { signal: inputListeners.signal })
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
  }, [cityLayout, forceUnavailable, focusOnNavigationKeys, onFocusStore, onOverview, onLifecycle, onStatus, selectable, stores])
  useEffect(() => { syncCityStateRef.current?.() }, [focusedStoreId, hasFocusPanel, selectionLocked])

  const citySelection = cityLayout && selectable
  const scene = <div className={cityLayout ? 'scene-frame scene-city' : 'scene-frame'}>
    <div className="scene-content" ref={hostRef} />
    {cityLayout && selectable && <div className="scene-block-controls" ref={blockControlsRef} hidden>
      <button className="action action-secondary" type="button">이전 판</button>
      <span role="status" />
      <button className="action action-secondary" type="button">다음 판</button>
    </div>}
    {selectable && <button ref={overviewButtonRef} className="scene-overview action action-secondary"
      type="button" hidden>전체 보기</button>}
    {citySelection && <div ref={storeControlsRef} className="scene-store-controls" hidden>
      <button className="action action-secondary" type="button" aria-label="이전 점포"><Icon name="left" size={22} /></button>
      <button className="action action-secondary" type="button" aria-label="다음 점포"><Icon name="right" size={22} /></button>
    </div>}
    {!citySelection && focusPanel}
  </div>
  if (!citySelection) return scene
  return <div className="store-city-picker" onBlur={event => {
    if (!event.currentTarget.contains(event.relatedTarget)
      && !(selectionLocked && !event.relatedTarget && event.target.disabled)) leaveCityRef.current?.()
  }}>
    {scene}
    {focusPanel}
  </div>
}
