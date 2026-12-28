import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { Button } from '../../components/ui/Button.jsx'

const types = catalog([
  { value: 'owner', label: fixed("appheader.owner") },
  { value: 'staff', label: fixed("appheader.staff") },
])

/** 점주와 점원 중 로그인할 계정 유형을 선택하게 한다. */
export function AccountTypeTabs({ role, pending, onChange }) {
  return (
    <div role="group" aria-label={t("accounttypetabs.signInAccountType")} className="account-types">
      {types.map(({ value, label }) => (
        <Button key={value} secondary={role !== value} aria-pressed={role === value}
          onClick={() => onChange(value)} disabled={pending}>{label}</Button>
      ))}
    </div>
  )
}
