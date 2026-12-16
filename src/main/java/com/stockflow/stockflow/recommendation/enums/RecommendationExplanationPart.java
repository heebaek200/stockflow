package com.stockflow.stockflow.recommendation.enums;

/**
 * AI가 선택할 수 있는 추천 설명의 구성 요소다.
 * 실제 설명 문장과 수량은 서버에서 생성한다.
 */
public enum RecommendationExplanationPart {

    // 매장 소비 이력 또는 상권 참고량을 사용한 근거
    SOURCE,

    // 커버 기간과 해당 기간의 예상 소비량
    DEMAND,

    // 입고일 시작 예상 가용재고
    AVAILABLE_STOCK,

    // 품목 설정에 따라 산정된 안전재고
    SAFETY_STOCK,

    // 최소 주문량 및 발주 단위 적용 기준
    ORDER_RULE,

    // 서버에서 최종 확정한 권장 추가 발주량
    RESULT
}