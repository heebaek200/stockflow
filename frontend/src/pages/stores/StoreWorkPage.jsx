import { Icon } from '../../components/ui/Icon.jsx'
import { useCallback, useMemo, useState } from 'react'
import { ThreeStorePicker } from '../../components/three/ThreeStorePicker.jsx'
import { toSceneStores } from '../../components/three/sceneLayout.js'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'

const WORK_ACTIONS = [
  ['receipts', 'incoming', '실입고 입력', '실제로 받은 수량 입력'],
  ['sales', 'receipt', '판매 입력', '판매 수량과 금액 입력'],
  ['issues', 'outgoing', '출고 입력', '소비 또는 폐기·분실 기록'],
  ['stocktakes', 'checklist', '실사 입력', '실물 재고 확인'],
  ['handover-posts', 'message', '인수인계 게시판', '교대 근무 내용 확인'],
  ['items', 'box', '품목·재고', '품목별 현재고 조회'],
]

/** 현재 계정의 배정 점포명과 이용 가능한 업무 진입 경로를 표시한다. */
export function StoreWorkPage({ account, storeId }) {
  const [webglAvailable, setWebglAvailable] = useState(null)
  const assignedStoreId = account?.staffContext?.storeId ?? storeId
  const storeName = account?.entitlementActive && String(account.staffContext?.storeId ?? '') === String(storeId)
    ? account.staffContext?.storeName : undefined
  const sceneStores = useMemo(() => toSceneStores([
    { id: assignedStoreId, name: storeName ?? '배정 점포' },
  ]), [assignedStoreId, storeName])
  const updateWebglStatus = useCallback(available => setWebglAvailable(available), [])

  const showScene = webglAvailable !== false
  return <section className={showScene ? 'management-page staff-work with-scene' : 'management-page staff-work'}
    aria-labelledby="staff-work-title">
    {showScene && <div className="staff-work-scene" aria-hidden="true">
      <ThreeStorePicker stores={sceneStores} selectable={false} onStatus={updateWebglStatus} />
    </div>}
    <header className="staff-work-heading">
      <h1 id="staff-work-title" className="page-title">점원 업무</h1>
      <p>{storeName ? <>배정 점포 <strong>{storeName}</strong></> : '배정 점포 확인 필요'}</p>
    </header>
    {!showScene && <StatusMessage warning>3D 표시를 사용할 수 없습니다. 배정 점포 정보와 업무 메뉴는 계속 사용할 수 있습니다.</StatusMessage>}
    <nav className="task-tiles" aria-label="점원 업무 메뉴">
      {WORK_ACTIONS.map(([path, icon, label, description]) => <a key={path} aria-label={label}
        href={`/stores/${assignedStoreId}/${path}`}>
        <span className="item-glyph"><Icon name={icon} size={21} /></span>
        <span><strong>{label}</strong><small>{description}</small></span>
        <Icon name="right" size={16} />
      </a>)}
    </nav>
  </section>
}
