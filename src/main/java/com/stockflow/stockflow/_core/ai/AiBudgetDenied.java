package com.stockflow.stockflow._core.ai;

/** 공유 예산 거절은 공급자 장애와 구분하며 외부 오류 원문을 보관하지 않는다. */
public final class AiBudgetDenied extends RuntimeException {
    public AiBudgetDenied() {
        super("AI 공유 예산을 사용할 수 없습니다.", null, false, false);
    }
}
