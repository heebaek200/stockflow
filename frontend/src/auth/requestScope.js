// 탭마다 한 번에 한 업무 화면만 열리며, 같은 점포를 다시 열어도 이전 요청은 되살리지 않는다.
let currentScope

/**
 * 현재 업무 화면이 유효한지 확인하는 함수를 등록한다.
 * @param {() => boolean} isCurrent 저장·조회 직전과 응답 시점에 실행할 검사
 * @returns {() => void} 화면을 떠날 때 대기 중인 작업도 무효화하는 정리 함수
 */
export function bindRequestScope(isCurrent) {
  const scope = () => currentScope === scope && isCurrent()
  currentScope = scope
  return () => {
    if (currentScope === scope) currentScope = undefined
  }
}

/** 확인창이나 인증 갱신을 기다리기 전에 시작한 화면의 검사를 보관한다. */
export function captureRequestScope() {
  return currentScope ?? (() => true)
}
