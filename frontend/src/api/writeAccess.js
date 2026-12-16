/** 저장 API의 공개 오류 코드에 맞춰 편집이 중단된 이유를 안내한다. */
export function writeAccessMessage(error) {
  if (error?.code === 'ENTITLEMENT_REQUIRED') return '이용권을 확인해 주세요. 현재 변경사항을 저장할 수 없습니다.'
  if (error?.code === 'ACCESS_DENIED') return '변경 권한이 없습니다.'
  return ''
}
