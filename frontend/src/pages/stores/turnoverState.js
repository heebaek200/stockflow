export const unavailableMessages = {
  NO_CLOSING_STOCK_DATA: '조회 기간에 평균을 계산할 수 있는 마감 재고가 없습니다.',
  ZERO_AVERAGE_CLOSING_STOCK: '평균 재고가 0이어서 회전율을 계산할 수 없습니다.',
  DIVISION_BY_ZERO: '사용자 수식에서 0으로 나누는 항목이 있습니다.',
}
export const templates = {
  NET_SALES: '순판매량 ÷ 일마감 평균 재고',
  CONSUMPTION_ISSUES: '소비 출고량 ÷ 일마감 평균 재고',
  CUSTOM: '직접 입력',
}
export function initialTurnoverRange(now = new Date()) {
  const today = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit', day: '2-digit' }).format(now)
  return { fromDate: `${today.slice(0, 7)}-01`, toDate: today }
}
/** 새 조건의 렌더부터 이전 결과를 숨기고 늦은 성공·실패를 모두 폐기한다. */
export function createTurnoverRequest(fetchData) {
  let generation = 0
  let controller
  let snapshot = { pending: true, data: null, error: null }
  const listeners = new Set()
  const publish = value => { snapshot = value; listeners.forEach(listener => listener()) }
  return {
    subscribe: listener => { listeners.add(listener); return () => listeners.delete(listener) },
    getSnapshot: () => snapshot,
    cancel: () => {
      generation++
      controller?.abort()
      controller = undefined
    },
    async load(...args) {
      controller?.abort()
      controller = new AbortController()
      const current = ++generation
      const activeController = controller
      publish({ pending: true, data: null, error: null })
      try {
        const data = await fetchData(...args, activeController.signal)
        if (current === generation) publish({ pending: false, data, error: null })
      } catch (error) {
        if (current === generation) publish({ pending: false, data: null, error })
      } finally {
        if (controller === activeController) controller = undefined
      }
    },
  }
}
