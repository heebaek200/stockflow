import { useEffect, useState } from 'react'
import { getCurrentAccount } from '../api/accountApi.js'
import { routes } from '../app/routes.js'
import { Icon } from '../components/ui/Icon.jsx'
import { StatusMessage } from '../components/ui/StatusMessage.jsx'

function useFreshAccountForEntitlement(error, account) {
  const [refreshed, setRefreshed] = useState()
  useEffect(() => {
    if (error?.code !== 'ENTITLEMENT_REQUIRED' || !error.traceId) {
      setRefreshed(undefined)
      return
    }
    const controller = new AbortController()
    getCurrentAccount({ signal: controller.signal }).then(latest => {
      if (!controller.signal.aborted) setRefreshed({ traceId: error.traceId, account: latest })
    }).catch(() => {})
    return () => controller.abort()
  }, [error?.code, error?.traceId, account?.accountId])
  return refreshed && refreshed.traceId === error?.traceId ? refreshed.account : account
}

/** 이용권 상태와 역할에 맞는 안내 문구와 복귀 경로를 한 곳에서 선택한다. */
function accessView(error, account) {
  if (error?.code === 'ENTITLEMENT_REQUIRED') {
    if (account?.role === 'STAFF') {
      const noActiveEntitlement = account.entitlementActive === false
      return {
        title: '이용권 확인 필요',
        icon: 'wallet',
        message: noActiveEntitlement
          ? '소속 점포에 유효한 이용권이 없어 점포 업무에 접근할 수 없습니다. 이용권 만료 또는 결제 상태를 점주에게 확인해 달라고 요청해 주세요.'
          : '소속 점포의 이용권 상태를 확인할 수 없어 점포 업무에 접근할 수 없습니다. 점주에게 이용권 상태를 확인해 달라고 요청해 주세요.',
        href: routes.account,
        link: '내 계정으로 이동',
      }
    }

    const expired = account?.ownerContext?.entitlementState === 'INACTIVE'
    const notPurchased = account?.ownerContext?.entitlementState === 'NOT_PURCHASED'
    return {
      title: expired ? '이용권 만료' : '이용권 확인 필요',
      icon: 'wallet',
      message: expired
        ? '이용권이 만료되어 이 업무의 등록·수정이 제한됩니다. 기존 이력은 조회할 수 있습니다. 점주는 이용권 화면에서 재결제할 수 있습니다.'
        : notPurchased
          ? '이용권 결제 전에는 이 업무의 등록·수정이 제한됩니다. 기존 이력은 조회할 수 있으며, 이용권 화면에서 결제할 수 있습니다.'
          : '이용권 상태를 확인할 수 없어 이 업무의 등록·수정이 제한됩니다. 기존 이력은 조회할 수 있으며, 이용권 화면에서 상태를 확인해 주세요.',
      href: routes.billing,
      link: '결제·환불로 이동',
      expired,
    }
  }

  if (error?.code === 'ACCESS_DENIED') {
    return {
      title: '권한 없음',
      icon: 'lock',
      message: '이 점포 또는 기능에 접근할 권한이 없습니다. 점포 배정과 계정 권한을 확인해 주세요.',
      href: routes.account,
      link: '내 계정으로 이동',
    }
  }

  if (error?.code === 'RESOURCE_NOT_FOUND') {
    return {
      title: '화면을 찾을 수 없음',
      icon: 'search',
      message: '주소를 확인해 주세요.',
      href: account ? routes.account : routes.login,
      link: '첫 화면으로 이동',
    }
  }

  return {
    title: '접근 안내',
    icon: 'alert',
    message: '요청을 처리할 수 없습니다. 잠시 후 다시 확인해 주세요.',
    href: account ? routes.account : routes.login,
    link: '첫 화면으로 이동',
  }
}

/** 현재 화면 안에서도 공통 접근 오류 문구를 표시한다. */
export function AccessErrorNotice({ error, account }) {
  const currentAccount = useFreshAccountForEntitlement(error, account)
  const view = accessView(error, currentAccount)
  const isError = view.expired ?? error?.code !== 'ENTITLEMENT_REQUIRED'
  return (
    <>
      <StatusMessage error={isError} traceId={error?.traceId}>
        {view.message}
        {error?.code === 'ENTITLEMENT_REQUIRED' && (
          <>
            {' '}
            <a className="font-semibold underline" href={view.href}>
              {view.link}
            </a>
          </>
        )}
      </StatusMessage>
      {!isError && error?.traceId && (
        <details key={error.traceId} className="mt-2 text-xs">
          <summary className="w-fit cursor-pointer font-semibold underline">문의용 상세</summary>
          <p className="mt-1">문의 시 요청 추적 ID: <code className="whitespace-pre-wrap">{error.traceId}</code></p>
        </details>
      )}
    </>
  )
}

/** 만료된 이용권의 다음 행동을 업무 화면 안에서 바로 안내한다. */
export function EntitlementNotice({ account, expired = false, error }) {
  const resolvedAccount = !error && expired && account?.role === 'OWNER'
    ? { ...account, ownerContext: { ...account.ownerContext, entitlementState: 'INACTIVE' } }
    : account
  return <AccessErrorNotice error={error ?? { code: 'ENTITLEMENT_REQUIRED' }} account={resolvedAccount} />
}

/** 이용권 만료, 일반 권한 거절, 없는 화면을 서로 다른 안내로 표시한다. */
export function AccessErrorPage({ error, account }) {
  const currentAccount = useFreshAccountForEntitlement(error, account)
  const view = accessView(error, currentAccount)

  return (
    <section className="panel mx-auto my-[clamp(1rem,9vh,6rem)] max-w-lg justify-items-center px-5 py-8 text-center sm:p-10"
      aria-labelledby="access-error-title">
      <span className="grid size-14 place-items-center rounded-full bg-highlight text-accent">
        <Icon name={view.icon} size={26} />
      </span>
      <h1 id="access-error-title" className="page-title">{view.title}</h1>
      <div className="w-full max-w-sm text-left">
        <StatusMessage error traceId={error?.traceId}>{view.message}</StatusMessage>
      </div>
      <a className="action action-primary mt-2 w-full sm:w-auto" href={view.href}>
        {view.link}<Icon name="arrow" size={16} />
      </a>
    </section>
  )
}
