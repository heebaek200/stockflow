import { catalog, fixed } from '../../i18n/catalog.js'
import { t } from '../../i18n/index.js'
import { setTheme, useTheme } from './theme.js'

const modes = catalog([
  ['light', fixed("themetoggle.light"), 'M16 12a4 4 0 1 1-8 0 4 4 0 1 1 8 0M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5M17.5 17.5 19 19M5 19l1.5-1.5M17.5 6.5 19 5'],
  ['dark', fixed("themetoggle.dark"), 'M21 13A9 9 0 1 1 11 3a8 8 0 0 0 10 10Z'],
])

/** 폼과 조회 조건을 그대로 두고 두 화면 모드 중 하나를 선택한다. */
export function ThemeToggle() {
  const theme = useTheme()
  return <div role="group" aria-label={t("themetoggle.displayMode")} className="theme-toggle">
    {modes.map(([mode, label, path]) => <button key={mode} type="button" aria-label={label + " " + t("themetoggle.mode")}
      aria-pressed={theme === mode} title={label + " " + t("themetoggle.mode")} onClick={() => setTheme(mode)}>
      <svg aria-hidden="true" width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor"
        strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round"><path d={path} /></svg>
      <span className="hidden xl:inline">{label}</span>
    </button>)}
  </div>
}
