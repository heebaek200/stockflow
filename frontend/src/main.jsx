import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { currentAccount, request, signIn, signOut } from './auth'
import { Button, Field, Layout, Message } from './components'
import './style.css'

function Signup() {
  const [email, setEmail] = useState('')
  const [id, setId] = useState('')
  const [proof, setProof] = useState('')
  const [error, setError] = useState()
  const [busy, setBusy] = useState(false)
  const [created, setCreated] = useState(false)

  async function submit(event) {
    event.preventDefault()
    const fields = new FormData(event.currentTarget)
    setBusy(true)
    setError(undefined)
    try {
      if (proof) {
        const password = fields.get('password')
        if ([...password].length < 8 || new TextEncoder().encode(password).length > 72) {
          setError({ fields: { password: '비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.' } })
          return
        }
        await request('/api/auth/owners/signup', {
          method: 'POST', body: { email, displayName: fields.get('displayName'), password, verificationToken: proof },
        })
        setCreated(true)
      } else if (id && event.nativeEvent.submitter?.value !== 'send') {
        const result = await request(`/api/auth/owners/email-verifications/${id}/confirm`, {
          method: 'POST', body: { code: fields.get('code') },
        })
        setProof(result.verificationToken)
      } else {
        const result = await request('/api/auth/owners/email-verifications', { method: 'POST', body: { email } })
        setId(result.verificationId)
      }
    } catch (failure) {
      setError(failure)
    } finally {
      setBusy(false)
    }
  }

  if (created) return (
    <section className="space-y-5">
      <h1 className="page-title">가입 완료</h1>
      <Message>점주 계정을 만들었습니다.</Message>
      <a className="text-[#204d35] underline" href="/login">로그인으로 이동</a>
    </section>
  )

  return (
    <section className="space-y-6">
      <h1 className="page-title">점주 가입</h1>
      <form onSubmit={submit} className="panel">
        <Field label="이메일" type="email" name="email" autoComplete="email" required maxLength={254}
          value={email} error={error?.fields?.email} disabled={busy} onChange={event => {
            setEmail(event.target.value)
            setId('')
            setProof('')
            setError(undefined)
          }} />
        {id && !proof && (
          <Field label="이메일 확인 코드" name="code" inputMode="numeric" autoComplete="one-time-code"
            maxLength={6} pattern="[0-9]{6}" required error={error?.fields?.code} />
        )}
        {proof && (
          <>
            <Message>이메일을 확인했습니다.</Message>
            <Field label="점주 이름" name="displayName" autoComplete="name" required maxLength={100} error={error?.fields?.displayName} />
            <Field label="비밀번호" type="password" name="password" autoComplete="new-password" required error={error?.fields?.password} />
          </>
        )}
        <Message error>{error?.retryAfter ? `${error.message} (${error.retryAfter}초)` : error?.message}</Message>
        <div className="flex flex-wrap gap-3">
          <Button type="submit" disabled={busy}>{proof ? '가입' : id ? '코드 확인' : '확인 코드 받기'}</Button>
          {id && !proof && <Button type="submit" value="send" formNoValidate secondary disabled={busy}>다시 보내기</Button>}
        </div>
      </form>
    </section>
  )
}

function Login() {
  const [role, setRole] = useState('owners')
  const [error, setError] = useState()
  const [busy, setBusy] = useState(false)
  const owner = role === 'owners'

  async function submit(event) {
    event.preventDefault()
    const fields = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true)
    setError(undefined)
    try {
      await signIn(role, fields)
      location.assign('/account')
    } catch (failure) {
      setError(failure)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="space-y-6">
      <h1 className="page-title">로그인</h1>
      <div role="group" aria-label="로그인 계정 유형" className="flex gap-3">
        {['owners', 'staff'].map(type => (
          <Button key={type} type="button" secondary={role !== type} aria-pressed={role === type}
            onClick={() => { setRole(type); setError(undefined) }} disabled={busy}>{type === 'owners' ? '점주' : '점원'}</Button>
        ))}
      </div>
      <form key={role} onSubmit={submit} className="panel">
        <Field label={owner ? '이메일' : '로그인 ID'} name={owner ? 'email' : 'loginId'}
          type={owner ? 'email' : 'text'} autoComplete="username" required maxLength={owner ? 254 : 64}
          error={error?.fields?.[owner ? 'email' : 'loginId']} />
        <Field label="비밀번호" name="password" type="password" autoComplete="current-password" required error={error?.fields?.password} />
        <Message error>{error?.message}</Message>
        <Button disabled={busy}>로그인</Button>
      </form>
    </section>
  )
}

function Account() {
  const [account, setAccount] = useState()
  const [error, setError] = useState()
  useEffect(() => {
    let active = true
    currentAccount().then(result => {
      if (active) setAccount(result)
    }).catch(failure => {
      if (!active) return
      if (failure.code === 'UNAUTHENTICATED') location.replace('/login')
      else setError(failure)
    })
    return () => { active = false }
  }, [])

  async function logout() {
    try {
      await signOut()
      location.replace('/login')
    } catch (failure) {
      setError(failure)
    }
  }

  return (
    <section className="space-y-5">
      <h1 className="page-title">내 계정</h1>
      <Message error>{error?.message}</Message>
      {!account && !error && <Message>계정 정보를 불러오는 중입니다.</Message>}
      {account && <div className="panel">
        <dl className="grid grid-cols-2 gap-3">
          <dt>이름</dt><dd>{account.displayName}</dd>
          <dt>계정 유형</dt><dd>{account.role === 'OWNER' ? '점주' : '점원'}</dd>
          <dt>이용권</dt><dd>{account.entitlementActive ? '사용 중' : '비활성'}</dd>
        </dl>
        <Button onClick={logout}>로그아웃</Button>
      </div>}
    </section>
  )
}

/** Renders the account entry and common error screens. */
function App() {
  const path = location.pathname
  let page
  if (path === '/signup') page = <Signup />
  else if (path === '/account') page = <Account />
  else if (path === '/' || path === '/login') page = <Login />
  else page = <Message error>화면을 찾을 수 없습니다.</Message>
  return <Layout>{page}</Layout>
}

createRoot(document.getElementById('root')).render(<App />)
