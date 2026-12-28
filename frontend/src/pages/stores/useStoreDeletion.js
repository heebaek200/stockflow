import { useState } from 'react'
import { deleteStore } from '../../api/storeApi.js'
import { useDeleteConfirmation } from '../../components/ui/Dialogs.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { getSelectedStoreId, markStoreSelected } from './storeSelectionState.js'

/** 선택 화면과 설정 화면에서 같은 확인 절차를 적용하고 삭제한 점포의 선택만 해제한다. */
export function useStoreDeletion(accountId, scope) {
  const confirm = useDeleteConfirmation(scope)
  const request = useRequestState()
  const [targetId, setTargetId] = useState()

  /** 사용자가 확인하고 서버가 삭제를 완료한 경우에만 true를 반환한다. */
  async function remove(id, name, onUnavailable) {
    if (request.pending || !await confirm(`${name} 점포를 삭제할까요?`,
      '삭제한 점포는 복구할 수 없습니다. 이용권과 결제 이력은 유지됩니다.')) return false
    setTargetId(id)
    return request.run(async () => {
      try {
        await deleteStore(id)
      } catch (error) {
        if (error.status === 404) clearSelection(id)
        if (error.status === 409 || error.status === 404) onUnavailable(error)
        throw error
      }
      clearSelection(id)
      return true
    })
  }

  /** 다른 탭에서 이미 삭제된 경우에도 해당 점포의 선택만 해제한다. */
  function clearSelection(id) {
    if (getSelectedStoreId(accountId) === String(id)) markStoreSelected(accountId, null)
  }

  return { remove, targetId, clearError: request.clearError, pending: request.pending, error: request.error }
}
