import { createRoot } from 'react-dom/client'
import { App } from './app/App.jsx'
import { DialogProvider } from './components/ui/Dialogs.jsx'
import './style.css'
import { initializeSocialAuth } from './auth/session.js'
import { LanguageBoundary } from './i18n/LanguageBoundary.jsx'

// 반환 쿼리는 로그인 페이지가 인증 확인 화면으로 가려지기 전에 한 번만 처리한다.
void initializeSocialAuth().catch(() => {})
createRoot(document.getElementById('root')).render(<LanguageBoundary><DialogProvider><App /></DialogProvider></LanguageBoundary>)
