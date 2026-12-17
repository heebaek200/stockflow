import { TextField } from '../../components/forms/TextField.jsx'

/** 등록과 수정에서 같은 점포 정보 입력 제약과 필드별 오류를 사용한다. */
export function StoreFields({ values, onChange, disabled, errors }) {
  return <fieldset className="management-fields" disabled={disabled}>
    <TextField label="점포 이름" name="name" required maxLength={100}
      value={values?.name} onChange={onChange} error={errors?.name} />
    <TextField label="상권 지역 코드" name="areaCode" maxLength={64}
      value={values?.areaCode} onChange={onChange} error={errors?.areaCode} />
    <TextField label="매출 구간" name="salesBand" maxLength={32}
      value={values?.salesBand} onChange={onChange} error={errors?.salesBand} />
    <TextField label="매장 규모" name="sizeBand" maxLength={32}
      value={values?.sizeBand} onChange={onChange} error={errors?.sizeBand} />
  </fieldset>
}
