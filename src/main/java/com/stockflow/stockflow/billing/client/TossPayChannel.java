package com.stockflow.stockflow.billing.client;

import com.stockflow.stockflow.billing.enums.PaymentProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 토스페이 테스트 채널 설정을 제공 */
@Component
public class TossPayChannel implements PaymentProviderChannel {

    private final String channelKey;

    public TossPayChannel(@Value("${PORTONE_TOSS_CHANNEL_KEY:}") String channelKey) {
        this.channelKey = channelKey;
    }

    @Override
    public PaymentProvider provider() {
        return PaymentProvider.TOSS_PAY;
    }

    @Override
    public String channelKey() {
        return channelKey;
    }
}
