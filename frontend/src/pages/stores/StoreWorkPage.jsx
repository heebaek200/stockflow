import { useCallback, useMemo, useState } from 'react'
import { routes } from '../../app/routes.js'
import { ThreeStorePicker } from '../../components/three/ThreeStorePicker.jsx'
import { toSceneStores } from '../../components/three/sceneLayout.js'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'

const WORK_ACTIONS = [
  { label: '인수인계 게시판', path: 'handover-posts' },
  { label: '실입고 입력', path: 'receipts' },
  { label: '판매 입력', path: 'sales' },
  { label: '출고 입력', path: 'issues' },
  { label: '실사 입력', path: 'stocktakes' },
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

  return (
    <section className="space-y-6" aria-labelledby="staff-work-title">
      <div>
        <p className="mb-2 text-sm font-semibold tracking-wide text-[#53745d]">STOCKFLOW · STAFF WORK</p>
        <h1 id="staff-work-title" className="page-title">점원 업무</h1>
      </div>
      <section className="panel space-y-5 [overflow-wrap:anywhere]" aria-labelledby="assigned-store-title">
        <div>
          <h2 id="assigned-store-title" className="text-lg font-bold">배정 점포</h2>
          <p className="text-sm text-[#5d6f62]">{storeName ?? '배정 점포 확인 필요'}</p>
        </div>
        {webglAvailable === false
          ? <StatusMessage warning>3D 표시를 사용할 수 없습니다. 배정 점포 정보와 업무 메뉴는 계속 사용할 수 있습니다.</StatusMessage>
          : <ThreeStorePicker stores={sceneStores} selectable={false} onStatus={updateWebglStatus} />}
        {webglAvailable === false && <div className="rounded-xl border border-[#dce4dc] bg-[#f5f7f3] p-4 font-semibold text-[#193c2b]">
          배정 점포 · {storeName ?? '배정 점포 확인 필요'}
        </div>}
        <nav className="grid gap-3 sm:grid-cols-2" aria-label="점원 업무 메뉴">
          {WORK_ACTIONS.map(action => <a
            key={action.path}
            className="flex min-h-16 items-center justify-between rounded-xl border border-[#dce4dc] bg-white px-5 py-4 font-semibold text-[#204d35] shadow-sm transition hover:border-[#7e9b85] hover:bg-[#f5f7f3] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#326047]"
            href={`/stores/${assignedStoreId}/${action.path}`}
          >
            <span>{action.label}</span><span aria-hidden="true">→</span>
          </a>)}
        </nav>
      </section>
    </section>
  )
}
