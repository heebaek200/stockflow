package com.stockflow.stockflow.billing.client;

import com.stockflow.stockflow.billing.enums.PaymentProvider;

/** 결제 수단별 PortOne 테스트 채널 정보를 제공 */
public interface PaymentProviderChannel {

    /** 이 채널에 연결된 결제 수단을 반환 */
    PaymentProvider provider();

    /** PortOne 테스트 채널 키를 반환 */
    String channelKey();
}
