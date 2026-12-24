import { TextField } from '../../components/forms/TextField.jsx'
import { ApiError } from '../../api/ApiError.js'

const storeNameMaxLength = 100

export function storeFormError(error) {
  if (error?.code !== 'VALIDATION_FAILED' || error.fieldCodes?.name !== 'OUT_OF_RANGE') return error
  const instruction = `점포 이름을 ${storeNameMaxLength}자 이내로 줄여 주세요.`
  return {
    ...error,
    message: '점포 이름이 너무 깁니다. 이름을 줄인 뒤 다시 제출해 주세요.',
    fields: { ...error.fields, name: instruction },
  }
}

export function validateStoreName(value) {
  const name = value.trim()
  if (!name) throw new ApiError(400, {
    code: 'VALIDATION_FAILED',
    message: '점포 이름을 확인해 주세요.',
    errors: [{ field: 'name', message: '공백을 제외한 점포 이름을 입력해 주세요.' }],
  })
  return name
}

/** 등록과 수정에서 같은 점포 정보 입력 제약과 필드별 오류를 사용한다. */
export function StoreFields({ values, onChange, disabled, errors }) {
  return <fieldset className="management-fields" disabled={disabled}>
    <TextField label="점포 이름" name="name" required maxLength={storeNameMaxLength}
      value={values?.name} onChange={onChange} error={errors?.name} />
    <TextField label="상권 지역 코드" name="areaCode" maxLength={64}
      value={values?.areaCode} onChange={onChange} error={errors?.areaCode} />
    <TextField label="매출 구간" name="salesBand" maxLength={32}
      value={values?.salesBand} onChange={onChange} error={errors?.salesBand} />
    <TextField label="매장 규모" name="sizeBand" maxLength={32}
      value={values?.sizeBand} onChange={onChange} error={errors?.sizeBand} />
  </fieldset>
}
