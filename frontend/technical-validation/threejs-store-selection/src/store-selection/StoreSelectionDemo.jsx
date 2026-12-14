import React, { useCallback, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { ThreeStorePicker } from './ThreeStorePicker.jsx'
import { createDemoStores, filterStores, getNextStoreId } from './storeNavigation.js'

const requestedStoreCountValue = new URLSearchParams(location.search).get('storeCount')
const requestedStoreCount = requestedStoreCountValue === null ? 7 : Number(requestedStoreCountValue)
const storeCount = Number.isInteger(requestedStoreCount) ? Math.max(2, Math.min(requestedStoreCount, 200)) : 7
const STORES = createDemoStores(storeCount)
const THREE_STORES = STORES.slice(0, 7)
const showDiagnostics = new URLSearchParams(location.search).get('diagnostics') === '1'

/** Seven-store validation harness for focus, explicit entry, fallback and lifecycle checks. */
export function StoreSelectionDemo() {
  const [showScene, setShowScene] = useState(true)
  const [webglAvailable, setWebglAvailable] = useState(null)
  const [selectedStoreId, setSelectedStoreId] = useState('')
  const [notice, setNotice] = useState('')
  const [query, setQuery] = useState('')
  const [activeStoreId, setActiveStoreId] = useState('')
  const [focusSource, setFocusSource] = useState('')
  const [lifecycle, setLifecycle] = useState([])
  const [fpsSamples, setFpsSamples] = useState([])
  const storeButtonRefs = useRef(new Map())
  const visibleStores = useMemo(() => filterStores(STORES, query), [query])

  const selectStore = useCallback((storeId, input) => {
    const store = STORES.find(item => item.id === storeId)
    if (!store) return
    setSelectedStoreId(storeId)
    setNotice(`${store.name} 선택됨 · 점포 ID ${store.id}`)
    window.__validation?.events.push({ storeId, input, at: performance.now() })
  }, [])

  const updateWebglStatus = useCallback(available => setWebglAvailable(available), [])
  const recordLifecycle = useCallback(event => setLifecycle(current => [...current, event]), [])
  const updateStoreFocus = useCallback((storeId, source) => {
    setActiveStoreId(storeId)
    setFocusSource(source)
  }, [])
  const updateControlFocus = useCallback(source => {
    setActiveStoreId('')
    setFocusSource(source)
  }, [])
  useLayoutEffect(() => {
    if (document.querySelector('.store-card')) {
      window.__validation.firstSelectableMs = Math.round(performance.now() - window.__validation.appStartMs)
    }
  }, [])
  React.useEffect(() => {
    if (!showDiagnostics) return undefined
    const interval = window.setInterval(() => setFpsSamples([...window.__validation.fps]), 500)
    return () => window.clearInterval(interval)
  }, [])
  const selectedStore = STORES.find(item => item.id === selectedStoreId)
  const activeStore = visibleStores.find(item => item.id === activeStoreId)

  const handleStoreKeyDown = (event, store) => {
    const nextStoreId = getNextStoreId(visibleStores, store.id, event.key)
    if (!nextStoreId) return
    event.preventDefault()
    setActiveStoreId(nextStoreId)
    storeButtonRefs.current.get(nextStoreId)?.focus()
  }

  if (selectedStore) {
    return <main className="shell">
      <header className="intro">
        <p className="eyebrow">STOCKFLOW · SAMPLE DESTINATION</p>
        <h1>{selectedStore.name}</h1>
        <p>호출 화면이 선택 이벤트의 점포 ID를 받아 해당 점포로 진입했습니다.</p>
      </header>
      <section className="arrival-card" aria-labelledby="arrival-title">
        <span className="store-icon arrival-icon" style={{ '--store-accent': selectedStore.accent }} aria-hidden="true">⌂</span>
        <div>
          <p className="eyebrow">선택된 점포</p>
          <h2 id="arrival-title">{selectedStore.name}</h2>
          <p className="arrival-meta">{selectedStore.location} · 점포 ID <code>{selectedStore.id}</code></p>
        </div>
        <button className="toggle-scene" type="button" onClick={() => setSelectedStoreId('')}>점포 선택으로 돌아가기</button>
      </section>
      <p className="destination-note">이 화면은 점포 ID 전달을 확인하는 샘플 호출 화면이며, 실제 서비스 라우팅은 연결하지 않습니다.</p>
    </main>
  }

  return (
    <main className="shell">
      <header className="intro">
        <p className="eyebrow">STOCKFLOW · TECHNICAL VALIDATION #11</p>
        <h1>관리할 점포를 선택해 주세요</h1>
        <p>{`3D 모델 ${THREE_STORES.length}곳을 키보드로 탐색하고, 전체 점포는 검색 목록으로 선택할 수 있습니다.`}</p>
      </header>

      <section className="picker" aria-labelledby="picker-title">
        <div className="section-heading">
          <div>
            <p className="eyebrow">STORE PICKER</p>
            <h2 id="picker-title">내 점포</h2>
          </div>
          <span className={`mode-pill ${webglAvailable === false ? 'mode-pill--fallback' : ''}`}>
            {webglAvailable === false ? '일반 목록 모드' : '3D + 일반 목록'}
          </span>
        </div>

        {showScene && webglAvailable !== false && <ThreeStorePicker
          stores={THREE_STORES}
          onSelect={selectStore}
          onStatus={updateWebglStatus}
          onLifecycle={recordLifecycle}
          onFocusStore={updateStoreFocus}
          forceUnavailable={new URLSearchParams(location.search).get('webgl') === 'off'}
        />}

        {showScene && webglAvailable === false && <div className="scene-placeholder" role="status">
          <strong>3D 표시를 사용할 수 없습니다</strong>
          <span>아래 점포 목록에서 선택할 수 있습니다.</span>
        </div>}

        {!showScene && <div className="scene-placeholder" role="status">3D 장면이 닫혔습니다. 다시 열어 반복 진입·이탈을 확인하세요.</div>}

        {webglAvailable === false && <p className="fallback-note" role="status">
          3D 표시를 사용할 수 없어도 아래 점포 버튼으로 같은 점포에 진입할 수 있습니다.
        </p>}

        {STORES.length > 5 && <label className="store-search-label" htmlFor="store-search">점포 검색</label>}
        {STORES.length > 5 && <input
          id="store-search"
          className="store-search"
          type="search"
          value={query}
          onChange={event => {
            setQuery(event.target.value)
            setActiveStoreId('')
            setFocusSource('search')
          }}
          onFocus={() => updateControlFocus('search')}
          placeholder="점포명, 지역 또는 점포 ID"
          aria-controls="store-list"
        />}
        <p className="keyboard-help" id="store-keyboard-help">
          키보드 초점 순서: Tab으로 3D 장면 → 검색창(있는 경우) → 점포 목록 → 선택 점포 열기 버튼으로 이동합니다. 3D 장면 안에서는 화살표/Home/End로 모델을 이동해 초점을 옮기고 Enter/Space로 진입합니다.
        </p>
        <div className="result-row">
          <p aria-live="polite" aria-atomic="true" className="selection-result">
            {activeStore ? `${activeStore.name} 선택됨 · 점포 ID ${activeStore.id}` : '점포를 선택해 주세요.'}
          </p>
          <button className="toggle-scene" type="button" disabled={!activeStore}
            onClick={() => selectStore(activeStore.id, 'button')}>선택 점포 열기</button>
        </div>
        <p className="store-count" aria-live="polite">{query ? `${visibleStores.length}곳 검색됨` : `전체 ${STORES.length}곳`}</p>
        <ul className="store-list" id="store-list" aria-label="점포 목록">
          {visibleStores.map(store => <li key={store.id}>
            <button
              ref={element => {
                if (element) storeButtonRefs.current.set(store.id, element)
                else storeButtonRefs.current.delete(store.id)
              }}
              className={`store-card ${activeStoreId === store.id ? 'store-card--selected' : ''}`}
              type="button"
              aria-describedby="store-keyboard-help"
              aria-pressed={activeStoreId === store.id}
              onFocus={() => updateStoreFocus(store.id, 'list')}
              onKeyDown={event => handleStoreKeyDown(event, store)}
              onClick={() => updateStoreFocus(store.id, 'list')}
            >
              <span className="store-icon" style={{ '--store-accent': store.accent }} aria-hidden="true">⌂</span>
              <span className="store-copy"><strong>{store.name}</strong><small>{store.location}</small></span>
              <span className="store-id">{store.id}</span>
              <span className="store-arrow" aria-hidden="true">↗</span>
            </button>
          </li>)}
          {visibleStores.length === 0 && <li className="no-stores">검색 결과가 없습니다.</li>}
        </ul>
        <p aria-live="polite" aria-atomic="true" className="keyboard-result">
          {activeStore
            ? `${focusSource === '3d' ? '3D 모델 초점' : '목록 초점'}: ${activeStore.name} · 점포 ID ${activeStore.id}. 선택 점포 열기 버튼으로 진입하세요.`
            : focusSource === 'search'
              ? '검색창 초점: 점포명, 지역 또는 점포 ID를 입력하세요.'
              : focusSource === 'scene-toggle'
                ? `${showScene ? '3D 장면 닫기' : '3D 장면 다시 열기'} 버튼에 초점이 있습니다.`
            : visibleStores.length
              ? 'Tab 키로 3D 장면에 초점을 옮기세요. 초점이 들어오면 3D 모델에 강조 표시가 나타납니다.'
              : '검색 결과가 없습니다. 검색어를 바꿔 보세요.'}
        </p>
        {showDiagnostics && <output className="validation-diagnostics" aria-label="검증 계측 결과">
          {`첫 목록 선택 가능 ${window.__validation.firstSelectableMs ?? '측정 중'} ms · `}
          {`첫 3D 프레임 ${window.__validation.firstFrameMs ?? '측정 중'} ms · `}
          {`FPS 표본 ${fpsSamples.slice(-6).join(', ') || '계측 중'} · `}
          {`장면 생성 ${lifecycle.filter(event => event.event === 'mounted').length}회 · `}
          {`장면 정리 ${lifecycle.filter(event => event.event === 'disposed').length}회 · `}
          {`정리 리소스 ${lifecycle.filter(event => event.event === 'disposed').reduce((sum, event) => sum + event.resourceCount, 0)}개`}
        </output>}

        <div className="result-row">
          <p aria-live="polite" aria-atomic="true" className="selection-result">
            {notice || '선택하면 점포 이름과 ID가 여기에 표시됩니다.'}
          </p>
          <button className="toggle-scene" type="button" onFocus={() => updateControlFocus('scene-toggle')} onClick={() => setShowScene(value => !value)}>
            {showScene ? '3D 장면 닫기' : '3D 장면 다시 열기'}
          </button>
        </div>
      </section>
      <footer>실제 서비스 적용 전 입력 방식·성능·WebGL 실패 동작을 검토하기 위한 독립 샘플입니다.</footer>
    </main>
  )
}
