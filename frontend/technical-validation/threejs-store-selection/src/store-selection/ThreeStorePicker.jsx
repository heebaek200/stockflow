import React, { useEffect, useRef } from 'react'
import { getScenePositions } from './storeNavigation.js'

const THREE_MODULE = 'https://cdn.jsdelivr.net/npm/three@0.187.0/build/three.module.js'

/** Renders pickable store landmarks and reports their IDs to the host screen. */
export function ThreeStorePicker({ stores, onSelect, onStatus, onLifecycle, onFocusStore }) {
  const hostRef = useRef(null)

  useEffect(() => {
    let disposed = false
    let renderer
    let resizeObserver
    let animationFrames = 0
    let fpsWindowStart = performance.now()
    let fpsWindowFrames = 0
    const removeListeners = []

    async function initialize() {
      try {
        if (new URLSearchParams(location.search).get('webgl') === 'off') {
          throw new Error('WebGL disabled by validation query parameter')
        }
        const THREE = await import(THREE_MODULE)
        if (disposed) return
        const canvas = document.createElement('canvas')
        canvas.className = 'scene-canvas'
        canvas.tabIndex = 0
        canvas.setAttribute('role', 'group')
        canvas.setAttribute('aria-label', '3D 점포 선택. Tab으로 장면에 들어가고 화살표로 모델을 이동하면 카메라가 따라갑니다.')
        canvas.setAttribute('aria-describedby', 'store-keyboard-help')
        canvas.setAttribute('aria-keyshortcuts', 'ArrowLeft ArrowRight ArrowUp ArrowDown Home End Enter Space')
        renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: 'low-power' })
        renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.5))
        renderer.setClearColor(0x000000, 0)
        hostRef.current.append(canvas)
        const focusLabel = document.createElement('span')
        focusLabel.className = 'scene-focus-label'
        focusLabel.hidden = true
        focusLabel.setAttribute('aria-hidden', 'true')
        hostRef.current.append(focusLabel)

        const scene = new THREE.Scene()
        const camera = new THREE.PerspectiveCamera(stores.length > 4 ? 42 : 34, 1, 0.1, 40)
        camera.position.set(0, 6.8, 12.5)
        camera.lookAt(0, 0.7, 0)
        const overviewCameraPosition = camera.position.clone()
        const overviewLookTarget = new THREE.Vector3(0, 0.7, 0)
        const currentLookTarget = overviewLookTarget.clone()
        const desiredCameraPosition = overviewCameraPosition.clone()
        const desiredLookTarget = overviewLookTarget.clone()
        let overviewFov = camera.fov
        let desiredFov = camera.fov
        let cameraFollowsFocus = false
        scene.add(new THREE.HemisphereLight(0xfff7e8, 0x708276, 2.2))
        const keyLight = new THREE.DirectionalLight(0xffffff, 2.3)
        keyLight.position.set(-3, 7, 4)
        scene.add(keyLight)

        const floorMaterial = new THREE.MeshStandardMaterial({ color: 0xe5ece3, roughness: 0.95 })
        const floor = new THREE.Mesh(new THREE.PlaneGeometry(18, 12), floorMaterial)
        floor.rotation.x = -Math.PI / 2
        floor.position.y = -0.1
        scene.add(floor)

        const pickables = []
        const resources = [floor.geometry, floorMaterial]
        const focusRings = new Map()
        const storeGroups = new Map()
        const raycaster = new THREE.Raycaster()
        const pointer = new THREE.Vector2()
        const scenePositions = getScenePositions(stores.length)
        const labelPosition = new THREE.Vector3()

        stores.forEach((store, index) => {
          const group = new THREE.Group()
          const position = scenePositions[index]
          group.position.set(position.x, 0, position.z)
          if (stores.length > 4) group.scale.setScalar(0.82)
          group.userData.storeId = store.id
          const accent = new THREE.Color(store.accent)
          const platformGeometry = new THREE.CylinderGeometry(1.62, 1.78, 0.28, 6)
          const platformMaterial = new THREE.MeshStandardMaterial({ color: accent, roughness: 0.72 })
          const platform = new THREE.Mesh(platformGeometry, platformMaterial)
          platform.position.y = 0.05
          group.add(platform)
          resources.push(platformGeometry, platformMaterial)

          const buildingGeometry = new THREE.BoxGeometry(1.35, 1.38, 1.1)
          const buildingMaterial = new THREE.MeshStandardMaterial({ color: 0xfffcf5, roughness: 0.8 })
          const building = new THREE.Mesh(buildingGeometry, buildingMaterial)
          building.position.y = 0.87
          group.add(building)
          resources.push(buildingGeometry, buildingMaterial)

          const roofGeometry = new THREE.ConeGeometry(1.05, 0.8, 4)
          const roofMaterial = new THREE.MeshStandardMaterial({ color: accent.clone().multiplyScalar(0.72), roughness: 0.8 })
          const roof = new THREE.Mesh(roofGeometry, roofMaterial)
          roof.rotation.y = Math.PI / 4
          roof.position.y = 1.94
          group.add(roof)
          resources.push(roofGeometry, roofMaterial)

          const doorGeometry = new THREE.BoxGeometry(0.3, 0.65, 0.06)
          const doorMaterial = new THREE.MeshStandardMaterial({ color: 0x765847, roughness: 0.8 })
          const door = new THREE.Mesh(doorGeometry, doorMaterial)
          door.position.set(0.12, 0.48, 0.58)
          group.add(door)
          resources.push(doorGeometry, doorMaterial)

          const focusRingGeometry = stores.length > 4
            ? new THREE.RingGeometry(1.62, 1.82, 32)
            : new THREE.RingGeometry(1.78, 1.98, 32)
          const focusRingMaterial = new THREE.MeshBasicMaterial({ color: 0x173f2c, side: THREE.DoubleSide })
          const focusRing = new THREE.Mesh(focusRingGeometry, focusRingMaterial)
          focusRing.rotation.x = -Math.PI / 2
          focusRing.position.y = 0.22
          focusRing.visible = false
          group.add(focusRing)
          focusRings.set(store.id, focusRing)
          storeGroups.set(store.id, group)
          resources.push(focusRingGeometry, focusRingMaterial)

          group.traverse(object => { if (object.isMesh) pickables.push(object) })
          scene.add(group)
        })

        function resize() {
          if (!hostRef.current || !renderer) return
          const { width, height } = hostRef.current.getBoundingClientRect()
          if (!width || !height) return
          renderer.setSize(width, height, false)
          camera.aspect = width / height
          overviewFov = stores.length > 4 ? (camera.aspect > 2 ? 28 : 42) : 34
          if (!cameraFollowsFocus) {
            camera.fov = overviewFov
            desiredFov = overviewFov
          }
          camera.updateProjectionMatrix()
        }
        resizeObserver = new ResizeObserver(resize)
        resizeObserver.observe(hostRef.current)
        resize()

        function pick(event) {
          const bounds = renderer.domElement.getBoundingClientRect()
          pointer.x = ((event.clientX - bounds.left) / bounds.width) * 2 - 1
          pointer.y = -((event.clientY - bounds.top) / bounds.height) * 2 + 1
          raycaster.setFromCamera(pointer, camera)
          const hit = raycaster.intersectObjects(pickables, false)[0]
          if (!hit) return
          let object = hit.object
          while (object && !object.userData.storeId) object = object.parent
          if (object?.userData.storeId) onSelect(object.userData.storeId, event.pointerType || 'mouse')
        }

        let keyboardFocusIndex = -1
        function showFocusedStore(index, followCamera = false) {
          keyboardFocusIndex = Math.max(0, Math.min(index, stores.length - 1))
          const store = stores[keyboardFocusIndex]
          focusRings.forEach((ring, storeId) => { ring.visible = storeId === store.id })
          focusLabel.textContent = store.name
          focusLabel.hidden = false
          canvas.setAttribute('aria-label', `3D 점포 초점: ${store.name}, 점포 ID ${store.id}. 방향키로 이동하고 Enter 또는 Space로 선택합니다.`)
          onFocusStore?.(store.id, '3d')
          if (followCamera) {
            const focusTarget = storeGroups.get(store.id).getWorldPosition(new THREE.Vector3())
            focusTarget.y = 0.95
            desiredLookTarget.copy(focusTarget)
            desiredCameraPosition.copy(focusTarget).add(new THREE.Vector3(0, 3.1, 5.9))
            desiredFov = camera.aspect > 2 ? 32 : 34
            cameraFollowsFocus = true
          }
        }
        function enterScene() {
          if (keyboardFocusIndex < 0) showFocusedStore(0)
        }
        function leaveScene() {
          keyboardFocusIndex = -1
          focusRings.forEach(ring => { ring.visible = false })
          focusLabel.hidden = true
          canvas.setAttribute('aria-label', '3D 점포 선택. Tab으로 장면에 들어가고 화살표로 모델을 이동하면 카메라가 따라갑니다.')
          onFocusStore?.('', '')
          desiredCameraPosition.copy(overviewCameraPosition)
          desiredLookTarget.copy(overviewLookTarget)
          desiredFov = overviewFov
          cameraFollowsFocus = false
        }
        function navigateScene(event) {
          if (event.key === 'Enter' || event.key === ' ' || event.key === 'Spacebar') {
            event.preventDefault()
            const store = stores[Math.max(0, keyboardFocusIndex)]
            if (store) onSelect(store.id, 'keyboard')
            return
          }

          let nextIndex = keyboardFocusIndex < 0 ? 0 : keyboardFocusIndex
          if (event.key === 'Home') nextIndex = 0
          else if (event.key === 'End') nextIndex = stores.length - 1
          else if (event.key === 'ArrowLeft' || event.key === 'ArrowUp') nextIndex -= 1
          else if (event.key === 'ArrowRight' || event.key === 'ArrowDown') nextIndex += 1
          else return

          event.preventDefault()
          showFocusedStore(nextIndex, true)
        }

        renderer.domElement.addEventListener('pointerup', pick)
        removeListeners.push(() => renderer?.domElement.removeEventListener('pointerup', pick))
        renderer.domElement.addEventListener('focus', enterScene)
        removeListeners.push(() => renderer?.domElement.removeEventListener('focus', enterScene))
        renderer.domElement.addEventListener('blur', leaveScene)
        removeListeners.push(() => renderer?.domElement.removeEventListener('blur', leaveScene))
        renderer.domElement.addEventListener('keydown', navigateScene)
        removeListeners.push(() => renderer?.domElement.removeEventListener('keydown', navigateScene))

        const reducedMotion = matchMedia('(prefers-reduced-motion: reduce)').matches
        let previousFrameTime
        renderer.setAnimationLoop(time => {
          animationFrames += 1
          fpsWindowFrames += 1
          if (time - fpsWindowStart >= 1000) {
            window.__validation?.fps.push(Math.round(fpsWindowFrames * 1000 / (time - fpsWindowStart)))
            fpsWindowStart = time
            fpsWindowFrames = 0
          }
          if (!reducedMotion) scene.rotation.y = Math.sin(time * 0.00025) * 0.055
          const elapsed = previousFrameTime == null ? 16 : Math.max(0, time - previousFrameTime)
          previousFrameTime = time
          const cameraEase = reducedMotion ? 1 : 1 - Math.exp(-elapsed / 140)
          camera.position.lerp(desiredCameraPosition, cameraEase)
          currentLookTarget.lerp(desiredLookTarget, cameraEase)
          if (Math.abs(camera.fov - desiredFov) > 0.01) {
            camera.fov += (desiredFov - camera.fov) * cameraEase
            camera.updateProjectionMatrix()
          }
          camera.lookAt(currentLookTarget)
          renderer.render(scene, camera)
          if (!focusLabel.hidden) {
            const store = stores[keyboardFocusIndex]
            const focusedGroup = storeGroups.get(store.id)
            focusedGroup.getWorldPosition(labelPosition)
            labelPosition.y += 2.55
            labelPosition.project(camera)
            const frameWidth = renderer.domElement.clientWidth
            const frameHeight = renderer.domElement.clientHeight
            const halfLabelWidth = focusLabel.offsetWidth / 2
            const labelX = (labelPosition.x * 0.5 + 0.5) * frameWidth
            const labelY = (-labelPosition.y * 0.5 + 0.5) * frameHeight
            focusLabel.style.left = `${Math.max(halfLabelWidth + 8, Math.min(frameWidth - halfLabelWidth - 8, labelX))}px`
            focusLabel.style.top = `${Math.max(focusLabel.offsetHeight + 8, Math.min(frameHeight - 8, labelY))}px`
          }
          if (animationFrames === 1) {
            if (window.__validation.firstFrameMs == null) {
              window.__validation.firstFrameMs = Math.round(performance.now() - window.__validation.appStartMs)
            }
            window.__validation.readyAt = performance.now()
          }
        })

        onStatus(true)
        const mountedAt = performance.now()
        window.__validation.lifecycle.push({ event: 'mounted', at: mountedAt })
        onLifecycle?.({ event: 'mounted', at: mountedAt })

        return () => {
          renderer?.setAnimationLoop(null)
          resizeObserver?.disconnect()
          removeListeners.forEach(remove => remove())
          resources.forEach(resource => resource.dispose())
          renderer?.dispose()
          renderer?.domElement.remove()
          const disposedAt = performance.now()
          window.__validation?.lifecycle.push({ event: 'disposed', at: disposedAt, resourceCount: resources.length })
          onLifecycle?.({ event: 'disposed', at: disposedAt, resourceCount: resources.length })
        }
      } catch (error) {
        if (!disposed) {
          console.warn('Three.js store picker unavailable; retaining the accessible store list.', error)
          onStatus(false)
          window.__validation.webglError = String(error)
        }
      }
    }

    let cleanup
    initialize().then(value => { cleanup = value })
    return () => {
      disposed = true
      cleanup?.()
    }
  }, [onLifecycle, onSelect, onStatus, stores])

  return <div className="scene-frame" ref={hostRef} />
}
