import { t } from '../i18n/index.js'
import { routes } from '../app/routes.js'
import { Icon } from '../components/ui/Icon.jsx'
import { StatusMessage } from '../components/ui/StatusMessage.jsx'

/** 이용권 상태와 역할에 맞는 안내 문구와 복귀 경로를 한 곳에서 선택한다. */
function accessView(error, account) {
  if (error?.code === 'ENTITLEMENT_REQUIRED') {
    if (account?.role === 'STAFF') {
      return {
        title: t("accesserrorpage.subscriptionExpired"),
        icon: 'wallet',
        message: t("accesserrorpage.theStoreOwnerSSubscriptionHasExpiredAskThe"),
        href: routes.account,
        link: t("accesserrorpage.goToMyAccount"),
      }
    }

    return {
      title: t("accesserrorpage.subscriptionVerificationRequired"),
      icon: 'wallet',
      message: t("accesserrorpage.aValidSubscriptionIsRequiredExistingRecordsAndPayments"),
      href: routes.billing,
      link: t("accesserrorpage.goToPaymentsAndRefunds"),
    }
  }

  if (error?.code === 'ACCESS_DENIED') {
    return {
      title: t("accesserrorpage.accessDenied"),
      icon: 'lock',
      message: t("accesserrorpage.youDoNotHaveAccessToThisStoreOr"),
      href: routes.account,
      link: t("accesserrorpage.goToMyAccount"),
    }
  }

  if (error?.code === 'RESOURCE_NOT_FOUND') {
    return {
      title: t("accesserrorpage.pageNotFound"),
      icon: 'search',
      message: t("accesserrorpage.pleaseCheckTheAddress"),
      href: account ? routes.account : routes.login,
      link: t("accesserrorpage.goToHome"),
    }
  }

  return {
    title: t("accesserrorpage.accessInformation"),
    icon: 'alert',
    message: t("accesserrorpage.unableToProcessTheRequestPleaseCheckAgainLater"),
    href: account ? routes.account : routes.login,
    link: t("accesserrorpage.goToHome"),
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
    <section className="panel mx-auto my-[clamp(1rem,9vh,6rem)] max-w-lg justify-items-center px-5 py-8 text-center sm:p-10"
      aria-labelledby="access-error-title">
      <span className="grid size-14 place-items-center rounded-full bg-highlight text-accent">
        <Icon name={view.icon} size={26} />
      </span>
      <h1 id="access-error-title" className="page-title">{view.title}</h1>
      <p role="alert" className="max-w-sm text-sm leading-relaxed break-keep text-muted">{view.message}</p>
      <a className="action action-primary mt-2 w-full sm:w-auto" href={view.href}>
        {view.link}<Icon name="arrow" size={16} />
      </a>
    </section>
  )
}
