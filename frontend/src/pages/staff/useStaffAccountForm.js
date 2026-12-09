import { useRef, useState, useSyncExternalStore } from 'react'
import { createStaffAccountForm } from './staffAccountForm.js'

/** 대상 계정이나 점포 목록 변경은 부모가 key로 구분한다. */
export function useStaffAccountForm(options) {
  const latest = useRef(options)
  latest.current = options
  const [form] = useState(() => createStaffAccountForm({ ...options,
    submit: body => latest.current.submit(body), onChanged: result => latest.current.onChanged?.(result),
  }))
  return { ...useSyncExternalStore(form.subscribe, form.getSnapshot), change: form.change, submit: form.submit }
}
