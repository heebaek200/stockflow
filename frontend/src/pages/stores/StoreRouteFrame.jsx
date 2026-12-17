import { useEffect, useState } from 'react'
import { AppLayout } from '../../components/layout/AppLayout.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { getStore } from '../../api/storeApi.js'
import { AccessErrorPage } from '../AccessErrorPage.jsx'

/** 점포별 경로의 점포를 먼저 확인한 뒤 해당 점포 메뉴와 화면을 표시한다. */
export function StoreRouteFrame({ account, path, storeId, page: Page, notice }) {
  const [store, setStore] = useState()
  const [error, setError] = useState()
  const [pending, setPending] = useState(true)
  const [retryKey, setRetryKey] = useState(0)

  useEffect(() => {
    let active = true
    const controller = new AbortController()
    setStore(undefined)
    setError(undefined)
    setPending(true)
    getStore(storeId, { signal: controller.signal }).then(result => {
      if (active) setStore(result)
    }).catch(failure => {
      if (active) setError(failure)
    }).finally(() => {
      if (active) setPending(false)
    })
    return () => {
      active = false
      controller.abort()
    }
  }, [storeId, retryKey])

  function updateStore(updated) {
    setStore(updated)
  }

  const accessError = ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(error?.code)

  return (
    <AppLayout account={account} path={path} store={store} wide>
      {notice && <StatusMessage error={notice.kind === 'failed'}>{notice.message}</StatusMessage>}
      {pending && <StatusMessage kind="loading">점포 정보를 확인하는 중입니다.</StatusMessage>}
      {!pending && accessError && <AccessErrorPage error={error} account={account} />}
      {!pending && error && !accessError && <>
        <FormError error={error} />
        {error.status !== 404 && <Button secondary onClick={() => setRetryKey(value => value + 1)}>다시 확인</Button>}
        <a className="ml-3 text-sm font-semibold text-accent underline" href="/stores">점포 목록으로</a>
      </>}
      {!pending && !error && store && <Page account={account} storeId={storeId} store={store} onStoreUpdated={updateStore} />}
    </AppLayout>
  )
}
