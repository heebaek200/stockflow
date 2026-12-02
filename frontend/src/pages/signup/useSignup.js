import { useState } from 'react'
import { ApiError } from '../../api/ApiError.js'
import { confirmVerification, createOwner, sendVerification } from '../../api/authApi.js'
import { useRequestState } from '../../hooks/useRequestState.js'

function validatePassword(password) {
  if ([...password].length < 8 || new TextEncoder().encode(password).length > 72) {
    throw new ApiError(400, {
      code: 'VALIDATION_FAILED',
      message: '입력값을 확인해 주세요.',
      errors: [{ field: 'password', message: '비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.' }],
    })
  }
}

/** 가입 폼의 진행 단계를 관리하고 코드 요청·확인·가입에 맞는 API를 각각 호출한다. */
export function useSignup() {
  const [email, setEmail] = useState('')
  const [verificationId, setVerificationId] = useState('')
  const [verificationToken, setVerificationToken] = useState('')
  const [complete, setComplete] = useState(false)
  const { pending, error, run, clearError } = useRequestState()
  const step = verificationToken ? 'details' : verificationId ? 'code' : 'email'

  function changeEmail(nextEmail) {
    setEmail(nextEmail)
    setVerificationId('')
    setVerificationToken('')
    clearError()
  }

  function sendCode() {
    return run(async () => {
      const result = await sendVerification(email)
      setVerificationId(result.verificationId)
    })
  }

  function verifyCode(code) {
    return run(async () => {
      const result = await confirmVerification(verificationId, code)
      setVerificationToken(result.verificationToken)
    })
  }

  function submitDetails(displayName, password) {
    return run(async () => {
      validatePassword(password)
      await createOwner({ email, displayName, password, verificationToken })
      setComplete(true)
    })
  }

  return { email, verificationId, step, pending, error, complete, changeEmail, sendCode, verifyCode, submitDetails }
}
