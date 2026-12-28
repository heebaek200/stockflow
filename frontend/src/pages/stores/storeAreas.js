// 행정안전부 KIKcd_H (2026-10-30, 말소 제외) https://www.mois.go.kr/frt/bbs/type001/commonSelectBoardArticle.do?bbsId=BBSMSTR_000000000052&nttId=130674
import areas from './administrativeAreas.json'

// 전포제1동은 기존 추천 비교 자료의 키를 유지한다.
export const storeAreas = Object.entries(areas).map(([code, name]) => code === '2623060000'
  ? ['SIM_BUSAN_JEONPO1', '부산광역시 부산진구 전포1동'] : [code, name])

const namesByCode = new Map(storeAreas)

/** 등록된 지역 코드를 점주가 알아볼 수 있는 이름으로 표시한다. */
export function storeAreaName(code) {
  return namesByCode.get(code) ?? (Object.hasOwn(areas, code) ? areas[code] : undefined)
}
