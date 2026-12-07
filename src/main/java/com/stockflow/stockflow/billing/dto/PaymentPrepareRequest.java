package com.stockflow.stockflow.billing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** 결제 준비 요청에 필요한 결제 수단을 전달 */
public record PaymentPrepareRequest(

        @NotBlank(message = "결제 수단은 필수입니다.")
        @Pattern(
                regexp = "KAKAOPAY|TOSS_PAY",
                message = "지원하지 않는 결제 수단입니다."
        )
        String provider

) {
}
