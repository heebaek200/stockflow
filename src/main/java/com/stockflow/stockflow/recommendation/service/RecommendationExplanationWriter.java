package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import com.stockflow.stockflow.recommendation.repository.RecommendationSnapshotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 서버 검증을 통과한 AI 설명을 추천 스냅샷에 저장한다.
 *
 * 추천 수량 산정과 설명 저장은 별도 트랜잭션으로 처리한다.
 * 설명 저장에 실패하더라도 이미 확정된 추천 결과는 유지한다.
 */
@Service
@RequiredArgsConstructor
class RecommendationExplanationWriter {

    private final RecommendationSnapshotRepository snapshots;
    private final StoreAuthorization authorization;

    /**
     * 인증된 점주의 추천 스냅샷에 검증된 AI 설명만 저장한다.
     *
     * 추천 산정 트랜잭션이 커밋된 이후 호출해야 한다.
     * 외부 AI 호출은 이 메서드의 트랜잭션에 포함하지 않는다.
     *
     * @return 설명이 정상적으로 저장된 경우에만 true
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean save(
            AccountPrincipal principal,
            long storeId,
            RecommendationResponse recommendation,
            String explanation) {
        return save(principal,storeId,recommendation,explanation,null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean save(AccountPrincipal principal,long storeId,RecommendationResponse recommendation,String explanation,
            java.util.List<com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart> parts) {

        // 점주 전용 기능이므로 점원의 접근을 차단한다.
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        // 산출 불가 결과에는 추천 스냅샷이 존재하지 않는다.
        // 발주량 0은 정상적인 산출 결과이므로 허용한다.
        if (recommendation.id() == null
                || recommendation.recommendedQuantity() == null) {
            return false;
        }

        // 응답이 없거나 공백뿐인 설명은 저장하지 않는다.
        if (explanation == null || explanation.isBlank()) {
            return false;
        }

        // 외부 AI 응답을 기다리는 동안 이용권이나 권한이
        // 변경됐을 수 있으므로 저장 직전에 다시 확인한다.
        StoreAuthorization.Scope scope = authorization.require(
                principal,
                storeId,
                StoreAuthorization.Permission.STORE_WRITE);

        // 인증된 소유 범위와 서버가 확정한 추천 식별자를 사용한다.
        // AI가 반환한 값으로 점포나 저장 대상을 결정하지 않는다.
        int updated = parts==null ? snapshots.saveAiExplanation(
                recommendation.id(),
                recommendation.itemId(),
                scope.storeId(),
                scope.ownerId(),
                explanation.strip()) : snapshots.saveAiExplanationWithComposition(recommendation.id(),recommendation.itemId(),scope.storeId(),scope.ownerId(),
                explanation.strip(),tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(parts),RecommendationExplanationTemplates.VERSION);

        // 대상 불일치 또는 중복 저장은 성공으로 처리하지 않는다.
        return updated == 1;
    }
}
