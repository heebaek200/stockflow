import { useEffect, useState } from 'react'
import { getStockAlertSettings, updateStockAlertSettings } from '../../api/storeApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'

/** 점포별 알림 채널과 한국 시각을 시간대 변환 없이 편집한다. */
export function StockAlertPanel({ storeId, entitlement }) {
  const [fields, setFields] = useState()
  const [loadError, setLoadError] = useState()
  const [retry, setRetry] = useState(0)
  const [saved, setSaved] = useState(false)
  const save = useRequestState()
  const canEdit = ['ACTIVE', 'NOT_PURCHASED'].includes(entitlement)

  useEffect(() => {
    let current = true
    setLoadError(undefined)
    getStockAlertSettings(storeId).then(
      data => { if (current) setFields(data) },
      error => { if (current) setLoadError(error) },
    )
    return () => { current = false }
  }, [storeId, retry])

  function change(event) {
    const { name, type, checked, value } = event.target
    setFields(previous => ({ ...previous, [name]: type === 'checkbox' ? checked : value }))
    setSaved(false)
    save.clearError()
  }

  async function submit(event) {
    event.preventDefault()
    if (!canEdit || save.pending) return
    setSaved(false)
    const result = await save.run(() => updateStockAlertSettings(storeId, fields))
    if (result) {
      setFields(result)
      setSaved(true)
    }
  }

  return (
    <section className="panel" aria-label="재고 알림">
      <h2 className="text-xl font-bold">재고 알림</h2>
      {loadError ? (
        <>
          <FormError error={loadError} />
          <Button secondary onClick={() => setRetry(value => value + 1)}>다시 시도</Button>
        </>
      ) : !fields ? (
        <StatusMessage>재고 알림 설정을 불러오는 중입니다.</StatusMessage>
      ) : (
        <form onSubmit={submit} className="space-y-4">
          <fieldset disabled={!canEdit || save.pending} className="grid gap-4 sm:grid-cols-2">
            <div className="flex items-center gap-6">
              <label><input type="checkbox" name="headerEnabled" checked={fields.headerEnabled} onChange={change} /> 헤더</label>
              <label><input type="checkbox" name="emailEnabled" checked={fields.emailEnabled} onChange={change} /> 이메일</label>
            </div>
            <TextField label="일일 발송 시각 (한국 시간)" type="time" name="dailySendAt" required
                       value={fields.dailySendAt} onChange={change} error={save.error?.fields?.dailySendAt} />
          </fieldset>
          <FormError error={save.error} />
          {saved && <StatusMessage>재고 알림 설정을 저장했습니다.</StatusMessage>}
          {canEdit && <Button type="submit" disabled={save.pending}>
            {save.pending ? '저장 중…' : '알림 설정 저장'}
          </Button>}
        </form>
      )}
    </section>
  )
}
