import { request } from './http.js'
import { currentLanguage } from '../i18n/index.js'

const ownerAuth = '/api/auth/owners'

/** 가입 폼에 입력한 이메일 주소로 확인 코드 발송을 요청한다. */
export function sendVerification(email) {
  return request(`${ownerAuth}/email-verifications`, { method: 'POST', body: { email, language: currentLanguage() } })
}

/** 이메일로 받은 확인 코드를 제출해 일회용 가입 확인 토큰을 받는다. */
export function confirmVerification(verificationId, code) {
  return request(`${ownerAuth}/email-verifications/${encodeURIComponent(verificationId)}/confirm`, {
    method: 'POST',
    body: { code },
  })
}

/** 확인된 이메일 주소로 점주 계정을 생성한다. */
export function createOwner(body) {
  return request(`${ownerAuth}/signup`, { method: 'POST', body })
}

/** 선택한 역할에 맞는 점주 또는 점원 로그인 API를 호출한다. */
export function login(role, body) {
  const path = role === 'owner' ? `${ownerAuth}/login` : '/api/auth/staff/login'
  return request(path, { method: 'POST', body })
}

/** 브라우저의 갱신 쿠키를 사용해 새 액세스 토큰을 받는다. */
export function refreshLogin() {
  return request('/api/auth/refresh', { method: 'POST' })
}

/** 액세스 토큰이나 갱신 쿠키를 사용해 현재 로그인 상태를 무효화한다. */
export function logout(accessToken) {
  return request('/api/auth/logout', { method: 'POST', accessToken })
}

/** 확인된 이메일과 브라우저의 일회성 소셜 가입 쿠키로 가입을 마친다. */
export function completeSocialSignup({ email, verificationToken }) {
  return request('/api/auth/social/complete', { method: 'POST', body: { email, verificationToken } })
}
