import { useSyncExternalStore } from 'react'

/** 현재 문서의 테마를 구독한다. 차트처럼 CSS만으로 갱신되지 않는 요소에 사용한다. */
export function useTheme() {
  return useSyncExternalStore(subscribe, () => document.documentElement.dataset.theme ?? 'light', () => 'light')
}

/** 사용자 선택을 현재 화면에 즉시 적용하고 같은 브라우저의 다음 방문을 위해 저장한다. */
export function setTheme(mode) {
  if (mode !== 'light' && mode !== 'dark') return
  document.documentElement.dataset.theme = mode
  const meta = document.querySelector('meta[name="theme-color"]')
  if (meta) meta.content = window.getComputedStyle(document.documentElement).getPropertyValue('--color-canvas').trim()
  try { window.localStorage.setItem('stockflow.theme', mode) } catch { /* 저장 불가 환경에서도 현재 화면은 유지한다. */ }
  window.dispatchEvent(new window.Event('stockflow:theme'))
}

/** 앱 전체를 다시 렌더링하지 않고 테마에 의존하는 컴포넌트에만 선택 변경을 알린다. */
function subscribe(listener) {
  window.addEventListener('stockflow:theme', listener)
  return () => window.removeEventListener('stockflow:theme', listener)
}
