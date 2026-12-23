import { EntryCard } from '../inventory/EntryLayout.jsx'
import { useEffect, useRef, useState } from 'react'
import { getStockAlertSettings, updateStockAlertSettings } from '../../api/storeApi.js'
import { writeAccessMessage } from '../../api/writeAccess.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { TextField } from '../../components/forms/TextField.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { AccessErrorPage } from '../AccessErrorPage.jsx'
import { EntitlementNotice } from '../AccessErrorPage.jsx'

/** 점포별 알림 채널과 한국 시각을 시간대 변환 없이 편집한다. */
export function StockAlertPanel({ storeId, entitlement }) {
  const [fields, setFields] = useState()
  const [loadError, setLoadError] = useState()
  const [writeDenied, setWriteDenied] = useState()
  const [retry, setRetry] = useState(0)
  const [saved, setSaved] = useState(false)
  const save = useRequestState()
  const submitting = useRef(false)
  const canEdit = !writeDenied && ['ACTIVE', 'NOT_PURCHASED'].includes(entitlement)

  useEffect(() => {
    let current = true
    const controller = new AbortController()
    setFields(undefined)
    setLoadError(undefined)
    setWriteDenied(undefined)
    save.clearError()
    getStockAlertSettings(storeId, { signal: controller.signal }).then(
      data => { if (current) setFields(data) },
      error => { if (current && !controller.signal.aborted) setLoadError(error) },
    )
    return () => { current = false; controller.abort() }
  }, [storeId, retry])

  function change(event) {
    const { name, type, checked, value } = event.target
    setFields(previous => ({ ...previous, [name]: type === 'checkbox' ? checked : value }))
    setSaved(false)
    save.clearError()
  }

  async function submit(event) {
    event.preventDefault()
    if (!canEdit || submitting.current || !fields) return
    submitting.current = true
    setSaved(false)
    try {
      const result = await save.run(async () => {
        try {
          return await updateStockAlertSettings(storeId, fields)
        } catch (error) {
          const message = writeAccessMessage(error)
          if (message) setWriteDenied(message)
          throw error
        }
      })
      if (result) {
        setFields(result)
        setSaved(true)
      }
    } finally {
      submitting.current = false
    }
  }

  return (
    <EntryCard heading="재고 알림" id="stock-alerts" icon="alert" aria-label="재고 알림">
      {loadError ? (
        ['ACCESS_DENIED', 'RESOURCE_NOT_FOUND'].includes(loadError.code)
          ? <AccessErrorPage error={loadError} account={{ role: 'OWNER' }} />
          : <>
              <FormError error={loadError} />
              <Button secondary onClick={() => setRetry(value => value + 1)}>다시 시도</Button>
            </>
      ) : !fields ? (
        <StatusMessage kind="loading">재고 알림 설정을 불러오는 중입니다.</StatusMessage>
      ) : (
        <form onSubmit={submit} className="entry-form">
          <fieldset disabled={!canEdit || save.pending} className="entry-form">
            <fieldset>
              <legend className="mb-1 font-semibold">재고 부족·과잉 알림 받기</legend>
              <div className="management-options">
                <label><input type="checkbox" name="headerEnabled" checked={fields.headerEnabled} onChange={change} />헤더</label>
                <label><input type="checkbox" name="emailEnabled" checked={fields.emailEnabled} onChange={change} />이메일</label>
              </div>
            </fieldset>
            <TextField label="일일 발송 시각 (한국 시간)" type="time" name="dailySendAt" required
                       value={fields.dailySendAt} onChange={change} error={save.error?.fields?.dailySendAt} />
          </fieldset>
          {writeDenied && <StatusMessage error>{writeDenied}</StatusMessage>}
          {!writeDenied && <FormError error={save.error} />}
          {!canEdit && !writeDenied && (entitlement === 'INACTIVE' ? <EntitlementNotice account={{ role: 'OWNER' }} expired />
            : <StatusMessage>현재 이용권 상태에서는 재고 알림 설정을 조회만 할 수 있습니다.</StatusMessage>)}
          {saved && <StatusMessage kind="success">재고 알림 설정을 저장했습니다.</StatusMessage>}
          {canEdit && <div className="management-actions"><Button type="submit" disabled={save.pending}>
            {save.pending ? '저장 중…' : '알림 설정 저장'}
          </Button></div>}
        </form>
      )}
    </EntryCard>
  )
}
