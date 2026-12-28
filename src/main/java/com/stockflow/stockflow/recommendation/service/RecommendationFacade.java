package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.recommendation.dto.RecommendationAiRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 발주 추천 실행과 AI 설명 생성의 처리 순서를 관리한다.
 *
 * 추천 계산과 외부 AI 호출의 트랜잭션을 분리하여
 * AI 장애가 이미 확정된 추천 결과에 영향을 주지 않도록 한다.
 */
@Service
@RequiredArgsConstructor
public class RecommendationFacade {

    private static final Logger log =
            LoggerFactory.getLogger(RecommendationFacade.class);

    private final RecommendationExecutionService executionService;
    private final RecommendationAiClient aiClient;
    private final RecommendationExplanationWriter explanationWriter;

    /**
     * 추천 결과를 먼저 확정하고 검증된 AI 설명을 추가한다.
     * 설명 생성 또는 저장에 실패하면 기존 추천 결과를 반환한다.
     */
    public RecommendationResponse recommend(
            AccountPrincipal principal,
            long storeId,
            RecommendationRequest request) {

        // 기존 추천 서비스에서 점포 소유권과 유효 이용권을 검사한다.
        // 추천 수량 계산 및 스냅샷 저장 실패는 기존 예외 처리 정책을 따른다.
        RecommendationResponse result =
                executionService.recommend(principal, storeId, request);

        // 산출 불가 결과에는 AI 설명을 생성하지 않는다.
        // 권장 발주량 0은 정상적인 계산 결과이므로 제외하지 않는다.
        if (!result.eligibleForAiExplanation()) {
            return result;
        }

        // 외부 트랜잭션이 남아 있다면 AI 호출을 생략한다.
        // 외부 응답을 기다리는 동안 DB 연결과 잠금이 유지되는 것을 방지한다.
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return result;
        }

        try {
            // 점포 ID, 계정 ID, JWT 등 내부 정보는 제외하고
            // 서버에서 확정한 추천 수량과 계산 근거만 전달한다.
            RecommendationAiRequest aiRequest =
                    RecommendationAiRequest.from(result);

            // Gemini 응답을 검증하고 서버 값으로 설명을 구성한다.
            // 소유권 검증이 완료된 점포 ID를 호출 제한에만 사용한다.
            // 외부 AI 요청 데이터에는 점포 ID를 포함하지 않는다.
            var generated = aiClient.explainWithParts(storeId, aiRequest);
            String explanation=generated==null ? null : generated.text();

            // AI 비활성화, 타임아웃, 응답 검증 실패 시 기본 추천을 유지한다.
            if (explanation == null || explanation.isBlank()) {
                return result;
            }

            // 별도 트랜잭션에서 점포 소유권과 이용권을 다시 확인한다.
            // 해당 점포의 추천 스냅샷에만 설명을 저장한다.
            boolean saved = explanationWriter.save(
                    principal, storeId, result, explanation,generated.parts());

            // DB에 저장되지 않은 설명은 성공 응답에 포함하지 않는다.
            if (!saved) {
                log.warn("발주 추천 AI 설명 저장 실패");
                return result;
            }

            // 저장에 성공한 설명만 기존 추천 결과에 추가한다.
            return result.withAiExplanation(explanation).withComposition(generated.parts(),RecommendationExplanationTemplates.VERSION);

        } catch (RuntimeException exception) {

            // AI 처리 및 설명 저장 장애가 기존 추천 결과를 훼손하지 않게 한다.
            // 개인정보와 외부 응답 원문을 제외하고 예외 유형만 기록한다.
            log.warn("발주 추천 AI 설명 처리 실패. 예외 유형={}",
                    exception.getClass().getSimpleName());

            return result;
        }
    }
}
