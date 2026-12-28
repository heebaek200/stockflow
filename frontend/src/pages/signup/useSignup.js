import { t } from '../../i18n/index.js'
import { useState } from 'react'
import { ApiError } from '../../api/ApiError.js'
import { createOwner } from '../../api/authApi.js'
import { useEmailVerification } from '../../hooks/useEmailVerification.js'

function validatePassword(password) {
  if ([...password].length < 8 || new TextEncoder().encode(password).length > 72) {
    throw new ApiError(400, {
      code: 'VALIDATION_FAILED',
      message: t("inventoryentry.pleaseCheckTheInputValues"), messageKey: "inventoryentry.pleaseCheckTheInputValues",
      errors: [{ field: 'password', message: t("usesignup.passwordMustBeAtLeast8CharactersAndAt"), messageKey: "usesignup.passwordMustBeAtLeast8CharactersAndAt" }],
    })
  }
}

/** 가입 폼의 진행 단계를 관리하고 코드 요청·확인·가입에 맞는 API를 각각 호출한다. */
export function useSignup() {
  const verification = useEmailVerification()
  const [complete, setComplete] = useState(false)

  function submitDetails(displayName, password) {
    return verification.submit(async ({ email, verificationToken }) => {
      validatePassword(password)
      await createOwner({ email, displayName, password, verificationToken })
      setComplete(true)
    })
  }

  return { ...verification, complete, submitDetails }
}
