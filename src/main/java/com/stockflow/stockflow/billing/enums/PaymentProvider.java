package com.stockflow.stockflow.billing.enums;

/** PaymentProvider의 저장 또는 공개 코드다. */
public enum PaymentProvider {
    KAKAOPAY, TOSS_PAY,
    /** 직접 연동 거래의 기존 값을 조회하기 위한 코드다. */
    TOSS_PAYMENTS
}
