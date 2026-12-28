package com.stockflow.stockflow.inventory.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.util.List;

/** 신규 입고와 판매 저장 전 수량 비교 결과다. */
public final class QuantityCheckResponse {
    private QuantityCheckResponse() {}

    /** 경고 대상만 요청 순서대로 반환하며 대상이 없으면 빈 목록을 사용한다. */
    public record Receipt(List<Warning> warnings) {}

    /** 입고 경고 품목의 중앙값과 표시용 배수다. */
    public record Warning(long itemId, BigDecimal medianQuantity, BigDecimal multiple) {}

    /** 점원이거나 경고가 없으면 중앙값과 배수를 null로 전달해 응답에서 제외한다. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Sale(boolean warning, BigDecimal medianQuantity, BigDecimal multiple) {}
}