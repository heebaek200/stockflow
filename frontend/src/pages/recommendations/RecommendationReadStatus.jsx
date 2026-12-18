import { FormError } from '../../components/forms/FormError.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { AccessErrorPage } from '../AccessErrorPage.jsx'

export function RecommendationReadStatus({ state, account, retry }) {
  if (state.pending) return <StatusMessage>조회 중입니다.</StatusMessage>
  if (!state.error) return null
  const denied = ['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(state.error.code)
  return <div className="space-y-3">{denied ? <AccessErrorPage error={state.error} account={account} /> : <FormError error={state.error} />}
    {!denied && Object.entries(state.error.fields ?? {}).map(([field, message]) => <StatusMessage key={field} error>{message}</StatusMessage>)}
    {!denied && <Button secondary onClick={retry}>다시 조회</Button>}</div>
}
