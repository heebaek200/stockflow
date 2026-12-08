package com.stockflow.stockflow.billing.client;

import com.stockflow.stockflow.billing.enums.PaymentProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 카카오페이 테스트 채널 설정을 제공 */
@Component
public class KakaoPayChannel implements PaymentProviderChannel {

    private final String channelKey;

    public KakaoPayChannel(@Value("${PORTONE_KAKAO_CHANNEL_KEY:}") String channelKey) {
        this.channelKey = channelKey;
    }

    @Override
    public PaymentProvider provider() {
        return PaymentProvider.KAKAOPAY;
    }

    @Override
    public String channelKey() {
        return channelKey;
    }
}
