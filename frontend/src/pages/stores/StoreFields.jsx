import { useMemo, useState } from 'react'
// 행정안전부 KIKcd_H (2026-10-30, 말소 제외) https://www.mois.go.kr/frt/bbs/type001/commonSelectBoardArticle.do?bbsId=BBSMSTR_000000000052&nttId=130674
import areas from './administrativeAreas.json'
import { TextField } from '../../components/forms/TextField.jsx'
import { ApiError } from '../../api/ApiError.js'

const storeNameMaxLength = 100

/** 이름 길이 오류를 수정 방법으로 바꾼다. */
export function storeFormError(error) {
  if (error?.code !== 'VALIDATION_FAILED' || error.fieldCodes?.name !== 'OUT_OF_RANGE') return error
  const instruction = `점포 이름을 ${storeNameMaxLength}자 이내로 줄여 주세요.`
  return {
    ...error,
    message: '점포 이름이 너무 깁니다. 이름을 줄인 뒤 다시 제출해 주세요.',
    fields: { ...error.fields, name: instruction },
  }
}

/** 공백만 있는 이름은 요청 전에 거절한다. */
export function validateStoreName(value) {
  const name = value.trim()
  if (!name) throw new ApiError(400, {
    code: 'VALIDATION_FAILED',
    message: '점포 이름을 확인해 주세요.',
    errors: [{ field: 'name', message: '공백을 제외한 점포 이름을 입력해 주세요.' }],
  })
  return name
}

const sales = {
  TIER_LOW: '50만 원 미만', TIER_MID: '50만 원 이상 120만 원 미만', TIER_HIGH: '120만 원 이상',
}
const sizes = {
  SMALL_TAKEOUT: '10평 미만', MEDIUM_STANDARD: '10평 이상 25평 미만', LARGE_BAKERY: '25평 이상',
}

// 전포제1동은 기존 추천 비교 자료의 키를 유지한다.
const regions = Object.entries(areas).map(([code, name]) => code === '2623060000'
  ? ['SIM_BUSAN_JEONPO1', '부산광역시 부산진구 전포1동'] : [code, name])

const regionNames = Object.fromEntries(regions)

/** 행정동의 ‘제’와 띄어쓰기 차이를 무시한다. */
function normalize(text) {
  return text.replace(/\s|제(?=\d)/g, '')
}

/** 검색이나 목록 갱신으로 기존 선택이 사라지지 않도록 선택값을 별도로 유지한다. */
function Choice({ label, name, options, value, onChange, error }) {
  return <label className="block text-sm font-semibold">{label}
    <select className="field mt-1" name={name} value={value} onChange={onChange} aria-invalid={!!error}>
      <option value="">선택 안 함</option>
      {value && !Object.hasOwn(options, value) && <option value={value}>{value}</option>}
      {Object.entries(options).map(([code, title]) => <option key={code} value={code}>{title}</option>)}
    </select>
    {error && <span className="text-danger">{error}</span>}
  </label>
}

/** 상권은 선택한 코드만 전송하고 명시적으로 해제한 항목은 null로 변환한다. */
export function storePayload(name, fields) {
  return { name, areaCode: fields.areaCode || null, salesBand: fields.salesBand || null, sizeBand: fields.sizeBand || null }
}

/** 등록과 수정에서 같은 점포 정보 입력 제약과 필드별 오류를 사용한다. */
export function StoreFields({ values, onChange, disabled, errors }) {
  const [query, setQuery] = useState('')
  const keyword = normalize(query)
  const matches = useMemo(() => regions.filter(([, title]) => normalize(title).includes(keyword)), [keyword])
  const results = matches.slice(0, 50)
  const options = Object.fromEntries(results)
  if (Object.hasOwn(regionNames, values.areaCode)) options[values.areaCode] = regionNames[values.areaCode]
  return <fieldset className="management-fields" disabled={disabled}>
    <TextField label="점포 이름" name="name" required maxLength={storeNameMaxLength}
      value={values.name} onChange={onChange} error={errors?.name} />
    <div>
      <TextField label="행정동 검색" type="search" placeholder="예) 전포1동"
        onKeyDown={event => {
          // 한글 조합 확정은 입력기에 맡기고 검색 중 폼의 암묵적 제출만 막는다.
          if (event.key === 'Enter' && !event.nativeEvent.isComposing) event.preventDefault()
        }}
        value={query} onChange={event => setQuery(event.target.value)} />
      <p className="mt-1 text-xs text-muted" role="status">
        {matches.length > results.length ? '앞 50건만 표시합니다. 지역명을 더 입력해 주세요.'
          : matches.length ? '상권 지역에서 선택해 주세요.' : '검색 결과가 없습니다.'}
      </p>
    </div>
    <div className="col-span-full">
      <Choice label="상권 지역" name="areaCode" options={options} value={values.areaCode}
        onChange={onChange} error={errors?.areaCode} />
    </div>
    <Choice label="일매출 구간" name="salesBand" options={sales} value={values.salesBand}
      onChange={onChange} error={errors?.salesBand} />
    <Choice label="매장 규모" name="sizeBand" options={sizes} value={values.sizeBand}
      onChange={onChange} error={errors?.sizeBand} />
  </fieldset>
}
