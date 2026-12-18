import { Button } from '../../components/ui/Button.jsx'

const types = [
  { value: 'owner', label: '점주' },
  { value: 'staff', label: '점원' },
]

/** 점주와 점원 중 로그인할 계정 유형을 선택하게 한다. */
export function AccountTypeTabs({ role, pending, onChange }) {
  return (
    <div role="group" aria-label="로그인 계정 유형" className="account-types">
      {types.map(({ value, label }) => (
        <Button key={value} secondary={role !== value} aria-pressed={role === value}
          onClick={() => onChange(value)} disabled={pending}>{label}</Button>
      ))}
    </div>
  )
}
