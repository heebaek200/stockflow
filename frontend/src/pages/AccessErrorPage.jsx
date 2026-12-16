import { routes } from '../app/routes.js'
import { StatusMessage } from '../components/ui/StatusMessage.jsx'

function accessView(error, account) {
  if (error?.code === 'ENTITLEMENT_REQUIRED') {
    if (account?.role === 'STAFF') {
      return {
        title: '이용권 만료',
        message: '소속 점주의 이용권이 만료되어 점포 업무에 접근할 수 없습니다. 점주에게 이용권 상태를 확인해 달라고 요청해 주세요.',
        href: routes.account,
        link: '내 계정으로 이동',
      }
    }

    return {
      title: '이용권 확인 필요',
      message: '이 기능에는 유효한 이용권이 필요합니다. 기존 기록 조회와 결제·환불은 이용권 화면에서 이용할 수 있습니다.',
      href: routes.billing,
      link: '결제·환불로 이동',
    }
  }

  if (error?.code === 'ACCESS_DENIED') {
    return {
      title: '권한 없음',
      message: '이 점포 또는 기능에 접근할 권한이 없습니다. 점포 배정과 계정 권한을 확인해 주세요.',
      href: routes.account,
      link: '내 계정으로 이동',
    }
  }

  if (error?.code === 'RESOURCE_NOT_FOUND') {
    return {
      title: '화면을 찾을 수 없음',
      message: '주소를 확인해 주세요.',
      href: account ? routes.account : routes.login,
      link: '첫 화면으로 이동',
    }
  }

  return {
    title: '접근 안내',
    message: '요청을 처리할 수 없습니다. 잠시 후 다시 확인해 주세요.',
    href: account ? routes.account : routes.login,
    link: '첫 화면으로 이동',
  }
}

/** 현재 화면 안에서도 공통 접근 오류 문구를 표시한다. */
export function AccessErrorNotice({ error, account }) {
  return <StatusMessage error>{accessView(error, account).message}</StatusMessage>
}

/** 이용권 만료, 일반 권한 거절, 없는 화면을 서로 다른 안내로 표시한다. */
export function AccessErrorPage({ error, account }) {
  const view = accessView(error, account)

  return (
    <section className="space-y-5" aria-labelledby="access-error-title">
      <h1 id="access-error-title" className="page-title">{view.title}</h1>
      <StatusMessage error>{view.message}</StatusMessage>
      <a className="text-[#204d35] underline" href={view.href}>
        {view.link}
      </a>
    </section>
  )
}
