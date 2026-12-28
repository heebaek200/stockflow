import { t } from '../../i18n/index.js'
import { useEffect, useMemo, useState, useSyncExternalStore } from 'react'
import { createLatestRequest } from '../../async/createLatestRequest.js'
import { AppLayout } from '../../components/layout/AppLayout.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { getStore } from '../../api/storeApi.js'
import { AccessErrorPage } from '../AccessErrorPage.jsx'

/** 점포별 경로의 점포를 먼저 확인한 뒤 해당 점포 메뉴와 화면을 표시한다. */
export function StoreRouteFrame({ account, path, storeId, page: Page, notice }) {
  const [retryKey, setRetryKey] = useState(0)
  const [storeOverride, setStoreOverride] = useState()
  const request = useMemo(() => createLatestRequest(
    signal => getStore(storeId, { signal }),
    { initialStatus: 'loading' },
  ), [storeId, retryKey])
  const state = useSyncExternalStore(request.subscribe, request.getSnapshot, request.getSnapshot)
  const store = storeOverride?.request === request ? storeOverride.store : state.data

  useEffect(() => {
    void request.load()
    return request.cancel
  }, [request])

  function updateStore(updated) {
    setStoreOverride({ request, store: updated })
  }

  const { pending, error } = state
  const accessError = ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(error?.code)

  return (
    <AppLayout account={account} path={path} store={store} wide>
      {notice && <StatusMessage error={notice.kind === 'failed'}>{notice.message}</StatusMessage>}
      {pending && <StatusMessage kind="loading">{t("storerouteframe.checkingStoreInformation")}</StatusMessage>}
      {!pending && accessError && <AccessErrorPage error={error} account={account} />}
      {!pending && error && !accessError && <>
        <FormError error={error} />
        {error.status !== 404 && <Button secondary onClick={() => setRetryKey(value => value + 1)}>{t("app.checkAgain")}</Button>}
        <a className="ml-3 text-sm font-semibold text-accent underline" href="/stores">{t("storerouteframe.backToStoreList")}</a>
      </>}
      {!pending && !error && store && <Page account={account} storeId={storeId} store={store} onStoreUpdated={updateStore} />}
    </AppLayout>
  )
}
