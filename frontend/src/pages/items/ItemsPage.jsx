import { useCallback, useEffect, useRef, useState } from 'react'
import { createItem, deleteItem, getItem, listItems, updateItem } from '../../api/inventoryApi.js'
import { FormError } from '../../components/forms/FormError.jsx'
import { Button } from '../../components/ui/Button.jsx'
import { useDeleteConfirmation } from '../../components/ui/Dialogs.jsx'
import { StatusMessage } from '../../components/ui/StatusMessage.jsx'
import { useRequestState } from '../../hooks/useRequestState.js'
import { ItemEditorForm } from './ItemEditorForm.jsx'
import { ItemStockPanel } from './ItemStockPanel.jsx'
import { ItemDialog } from './ItemDialog.jsx'
import { ItemList } from './ItemList.jsx'
import { useItemCatalog } from './useItemCatalog.js'
import { canRecordInventory } from '../inventory/inventoryEntry.js'
import { writeAccessMessage } from '../../api/writeAccess.js'
import { EntitlementNotice } from '../AccessErrorPage.jsx'

/** 재고 부족 지표에서 진입하면 첫 목록에 부족 품목만 표시한다. */
export function ItemsPage(props) {
    const low = new URLSearchParams(globalThis.location?.search).get('stock') === 'low'
    return <ItemWorkspace {...props}>
        {({ catalog, owner, canEdit, busy, createdId, hasDialog, account, onCreate, onSelect }) => <>
            <div className="flex flex-wrap items-center justify-between gap-3">
                <h1 className="page-title">품목·재고</h1>
                {canEdit && <Button className="item-create" aria-label="품목 등록" aria-haspopup="dialog"
                                    disabled={busy || !catalog.items} onClick={onCreate}>품목 등록</Button>}
            </div>
            <ItemList key={createdId} catalog={catalog} owner={owner} onSelect={onSelect} initialState={low && !createdId ? 'low' : ''} />
        </>}
    </ItemWorkspace>
}

/** 대시보드와 품목 목록이 같은 재고와 상세 창을 사용하고 점포·계정별로 선택과 초안을 격리한다. */
export function ItemWorkspace(props) {
    return <StoreItems key={`${props.storeId}:${props.account?.accountId}:${props.account?.role}`} {...props} />
}

/** 점포별 활성 품목과 현재고를 조회하고 점주의 품목 관리 동작을 연결한다. */
function StoreItems({ account, storeId, onApiError, children }) {
    const [detailRetry, setDetailRetry] = useState(0)
    const [createdId, setCreatedId] = useState()
    const [selection, setSelection] = useState()
    const [itemDetail, setItemDetail] = useState({})
    const [editor, setEditor] = useState()
    const [saving, setSaving] = useState(false)
    const [writeDenied, setWriteDenied] = useState()
    const savingMutation = useRef(false)
    const remove = useRequestState()

    const entitlement = account?.ownerContext?.entitlementState
    const canEdit = !writeDenied && account?.role === 'OWNER' && ['ACTIVE', 'NOT_PURCHASED'].includes(entitlement)
    const canDelete = canEdit && entitlement === 'ACTIVE'
    const confirmDelete = useDeleteConfirmation(canDelete ? selection : undefined)
    const busy = saving || remove.pending

    const accessCheck = useRef(null)

    useEffect(() => {
        const controller = new AbortController()
        accessCheck.current = { pending: null, reported: false, controller }
        return () => {
            accessCheck.current = null
            controller.abort()
        }
    }, [storeId, account?.role])

    /** 점원 조회가 거절되면 공통 화면에 알리고, 품목 404는 점포 접근을 한 번 더 확인한다. */
    const reportItemReadError = useCallback(async (error, fromList = false) => {
        const check = accessCheck.current
        if (account?.role !== 'STAFF' || !onApiError || !check || check.reported) return

        function report(accessError) {
            // 화면을 떠났거나 같은 화면에서 이미 처리한 거절은 다시 전달하지 않는다.
            if (accessCheck.current !== check || check.reported) return
            check.reported = true
            onApiError(accessError)
        }

        if (error?.code === 'ACCESS_DENIED' || error?.code === 'ENTITLEMENT_REQUIRED') {
            report(error)
            return
        }
        if (error?.code !== 'RESOURCE_NOT_FOUND') return
        if (fromList) {
            report(error)
            return
        }

        if (!check.pending) {
            check.pending = listItems(storeId, { page: 0, size: 1, signal: check.controller.signal })
                .finally(() => { check.pending = null })
        }

        try {
            await check.pending
        } catch (probeError) {
            if (['ACCESS_DENIED', 'ENTITLEMENT_REQUIRED', 'RESOURCE_NOT_FOUND'].includes(probeError?.code)) {
                report(probeError)
            }
        }
    }, [account?.role, onApiError, storeId])

    const catalog = useItemCatalog(storeId, reportItemReadError)

    useEffect(() => {
        let active = true
        // 신규 등록 응답에 상세 정보가 모두 들어 있으므로 등록 직후 중복 조회하지 않는다.
        if (!selection || String(itemDetail.item?.id) === selection) return undefined
        const controller = new AbortController()

        setItemDetail({})
        getItem(storeId, selection, { signal: controller.signal }).then(item => {
            if (active) setItemDetail({ item })
        }).catch(error => {
            if (!active) return
            setItemDetail({ error })
            void reportItemReadError(error)
        })

        return () => {
            active = false
            controller.abort()
        }
    }, [storeId, selection, itemDetail.item?.id, detailRetry, reportItemReadError])

    function selectItem(itemId) {
        if (selection === String(itemId)) return
        setSelection(String(itemId))
        setItemDetail({})
        setEditor(undefined)
        remove.clearError()
    }

    function closeDialog() {
        if (busy || savingMutation.current) return
        setEditor(undefined)
        setSelection(undefined)
        setItemDetail({})
        remove.clearError()
    }

    /** 저장 성공 시 목록의 같은 행과 현재 상세를 즉시 갱신한다. */
    async function saveItem(values) {
        if (savingMutation.current || !canEdit) return
        savingMutation.current = true
        setSaving(true)
        try {
            const item = editor === 'create'
                ? await createItem(storeId, values)
                : await updateItem(storeId, selection, values)

            catalog.saveRow(item, editor === 'create')
            if (editor === 'create') setCreatedId(String(item.id))
            setSelection(String(item.id))
            setItemDetail({ item })
            setEditor(undefined)
        } catch (error) {
            const message = writeAccessMessage(error)
            if (message) {
                setWriteDenied({
                    ...error,
                    code: error?.code,
                    message,
                    traceId: error?.traceId,
                })
            }
            throw error
        } finally {
            savingMutation.current = false
            setSaving(false)
        }
    }

    async function removeItem() {
        if (savingMutation.current || !canDelete) return
        if (!await confirmDelete('품목 삭제', '이 품목을 활성 목록에서 삭제하시겠습니까?')) return
        if (savingMutation.current) return

        // 삭제 응답은 204라 데이터가 없다. 성공 여부는 요청이 완료됐는지로 구분한다.
        savingMutation.current = true
        const deleted = await remove.run(async () => {
            try {
                await deleteItem(storeId, selection)
                return true
            } catch (error) {
                const message = writeAccessMessage(error)
                if (message) {
                    setWriteDenied({
                        ...error,
                        code: error?.code,
                        message,
                        traceId: error?.traceId,
                    })
                }
                throw error
            } finally {
                savingMutation.current = false
            }
        })
        if (!deleted) return

        catalog.removeRow(selection)
        setSelection(undefined)
        setItemDetail({})
        setEditor(undefined)
    }

    const item = itemDetail.item
    const owner = account?.role === 'OWNER'
    const editing = owner && Boolean(editor)
    const expired = entitlement === 'INACTIVE'
    const entitlementDenied = writeDenied?.code === 'ENTITLEMENT_REQUIRED'

    return <section className="space-y-4">
        {writeDenied && !editing && !selection && !entitlementDenied && (
            <FormError error={writeDenied} />
        )}
        {(expired || entitlementDenied) && !selection && !editing && (
            <EntitlementNotice
                account={account}
                expired={expired}
                error={entitlementDenied ? writeDenied : undefined}
            />
        )}
        {children({
            catalog,
            owner,
            canEdit,
            busy,
            createdId,
            expired,
            hasDialog: Boolean(selection || editing),
            account,
            onCreate: () => setEditor('create'),
            onSelect: selectItem,
        })}

        {(selection || editing) && <ItemDialog name={item?.name} editor={editor}
                                               busy={busy} onClose={closeDialog}>
            {(expired || entitlementDenied) && !editing &&
                <EntitlementNotice account={account} expired={expired} error={entitlementDenied ? writeDenied : undefined} />}
            {selection && !item && !itemDetail.error && <StatusMessage kind="loading">품목 정보를 불러오는 중입니다.</StatusMessage>}
            {itemDetail.error && <div className="space-y-3">
                <FormError error={itemDetail.error} />
                <Button secondary onClick={() => setDetailRetry(value => value + 1)}>다시 조회</Button>
            </div>}
            {item && <div hidden={editing}>
                {writeDenied && !editing && !remove.error && !entitlementDenied && (
                    <FormError error={writeDenied} />
                )}
                <ItemStockPanel key={`${selection}:${item.baseUnit}`} item={item} storeId={storeId} account ={account}
                                owner={owner} canInitialize={canEdit} canRecord={!writeDenied && canRecordInventory(account, storeId)}
                                onStockChanged={catalog.updateStock} onReadError={reportItemReadError}
                                onSaving={setSaving} busy={busy} onEdit={canEdit ? () => setEditor('edit') : undefined}
                                onDelete={canDelete ? removeItem : undefined} />
                <FormError error={remove.error} />
            </div>}
            {editing && <ItemEditorForm inDialog item={editor === 'edit' ? item : undefined}
                                        disabled={!canEdit} onSave={saveItem}
                                        disabledMessage={entitlement === 'INACTIVE' || entitlementDenied
                                            ? error => <EntitlementNotice account={account} expired={expired} error={error} /> : undefined}
                                        onCancel={editor === 'edit' ? () => setEditor(undefined) : closeDialog} />}
        </ItemDialog>}
    </section>
}
