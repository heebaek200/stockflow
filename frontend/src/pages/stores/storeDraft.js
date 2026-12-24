const key = 'stockflow.store-registration'

/** 현재 탭에서 같은 점주와 로그인 세대의 미완료 등록만 복원한다. */
export function readStoreDraft(accountId, generation) {
  try {
    const draft = JSON.parse(sessionStorage.getItem(key))
    if (draft && draft.accountId === accountId && draft.generation === generation
      && ['name', 'areaCode', 'salesBand', 'sizeBand'].every(k => typeof draft.fields?.[k] === 'string')) {
      return draft
    }
  } catch { /* 저장소 사용이 제한된 환경에서도 등록은 허용한다. */ }
  return { accountId, generation, fields: { name: '', areaCode: '', salesBand: '', sizeBand: '' }, uncertain: false }
}

/** 응답을 기다리는 중 이탈해도 결과 미확정 상태가 남도록 제출 전에 동기 기록한다. */
export function saveStoreDraft(draft) {
  try {
    if (draft) sessionStorage.setItem(key, JSON.stringify(draft))
    else sessionStorage.removeItem(key)
  } catch { /* 저장소를 쓸 수 없으면 화면 상태만 유지한다. */ }
}
