import React, { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import i18next from 'i18next'
import { initReactI18next, useTranslation } from 'react-i18next'
import resources from '../resources.json'
import { resolveLanguage, supported, errorText } from './language.mjs'
import { compatibleRequest } from './compatibleRequest.mjs'
import { TextField } from '../../../frontend/src/components/forms/TextField.jsx'
import { Button } from '../../../frontend/src/components/ui/Button.jsx'
import { FormError } from '../../../frontend/src/components/forms/FormError.jsx'
import '../../../frontend/src/style.css'

const storageKey = 'issue141.stage2.anonymousLanguage'
const readSelected = () => { try { return localStorage.getItem(storageKey) } catch { return null } }
await i18next.use(initReactI18next).init({ resources, lng: resolveLanguage({ selected: readSelected(), browser: navigator.languages }),
  supportedLngs: supported, fallbackLng: 'ko', load: 'currentOnly', interpolation: { escapeValue: false }, react: { useSuspense: false } })

function App() {
  const { t, i18n } = useTranslation()
  const [account, setAccount] = useState(null), [ready, setReady] = useState(false)
  const [draft, setDraft] = useState(''), [filter, setFilter] = useState(''), [page, setPage] = useState(1)
  const [checked, setChecked] = useState(false), [error, setError] = useState(null)
  const changeFor = current => i18n.changeLanguage(resolveLanguage({ account: current, selected: readSelected(), browser: navigator.languages }))
  useEffect(() => { document.documentElement.lang = i18n.language }, [i18n.language])
  useEffect(() => {
    compatibleRequest('/mock/me').then(async current => { setAccount(current); await changeFor(current); setReady(true) })
  }, [])
  async function login(key) {
    const current = await compatibleRequest('/mock/login', { method: 'POST', body: { key } })
    setAccount(current); await changeFor(current)
  }
  async function choose(language) {
    if (account) {
      const current = await compatibleRequest('/mock/preference', { method: 'PATCH', body: { preferredLanguage: language } })
      setAccount(current); await changeFor(current)
    } else {
      try { localStorage.setItem(storageKey, language) } catch { /* 현재 화면 선택은 저장 불가와 분리한다. */ }
      await i18n.changeLanguage(language)
    }
  }
  async function logout() {
    await compatibleRequest('/mock/logout', { method: 'POST' }); setAccount(null); await changeFor(null)
  }
  async function showError(kind) {
    try { await compatibleRequest('/mock/error/' + kind) } catch (failure) { setError(failure) }
  }
  const translatedError = error ? errorText(i18n, error) : null
  return <main className="app-content max-w-xl space-y-5" data-ready={ready}>
    <h1 data-testid="title" className="text-xl font-bold">{t('title')}</h1>
    <p>합성 계정과 대표 화면만 사용하는 2단계 검증입니다.</p>
    <label>언어<select data-testid="language" className="field" value={i18n.language} onChange={event => { void choose(event.target.value) }}>
      {supported.map(language => <option key={language} value={language}>{language}</option>)}
    </select></label>
    <p data-testid="account">{account ? `${account.role}:${account.accountId}` : 'anonymous'}</p>
    <div className="flex gap-2"><Button onClick={() => { void login('owner-a') }}>합성 점주 A</Button><Button onClick={() => { void login('staff-a') }}>합성 점원 A</Button><Button onClick={() => { void login('legacy-owner') }}>기존 계정 대역</Button><Button secondary onClick={() => { void logout() }}>로그아웃</Button></div>
    <TextField data-testid="draft" label={t('draft')} value={draft} onChange={event => setDraft(event.target.value)} />
    <TextField data-testid="filter" label={t('filter')} value={filter} onChange={event => setFilter(event.target.value)} />
    <span data-testid="page">{t('page', { page })}</span><Button data-testid="next" onClick={() => setPage(value => value + 1)}>{t('next')}</Button>
    <details data-testid="details"><summary>{t('detail')}</summary><label><input data-testid="checked" type="checkbox" checked={checked} onChange={event => setChecked(event.target.checked)} />{t('check')}</label></details>
    <p data-testid="fallback">{t('onlyKo')}</p>
    <div className="flex gap-2"><Button onClick={() => { void showError('legacy') }}>기존 오류</Button><Button onClick={() => { void showError('extended') }}>확장 오류</Button><Button onClick={() => { void showError('missing') }}>누락 오류</Button></div>
    <div data-testid="error"><FormError error={translatedError} /><p>{translatedError?.fields?.quantity}</p></div>
  </main>
}
createRoot(document.getElementById('root')).render(<App />)
