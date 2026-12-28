package com.stockflow.stockflow.recommendation.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.validation.RequestParameter;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.recommendation.dto.RecommendationRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import com.stockflow.stockflow.recommendation.service.RecommendationFacade;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** 점포별 품목의 예상 수요와 권장 추가 발주량 산정 API를 제공한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping(
        path = "/api/stores/{storeId}/recommendations",
        produces = MediaType.APPLICATION_JSON_VALUE)
public class RecommendationApiController {

    private final RecommendationFacade recommendationFacade;
    private final com.stockflow.stockflow.recommendation.service.RecommendationPresentation presentation;

    /**
     * 예정 입고일을 기준으로 발주 추천을 실행한다.
     * 추천 저장에 성공하면 201, 산정 근거가 부족하면 200을 반환한다.
     */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<RecommendationResponse>> recommend(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestBody JsonNode body,@org.springframework.web.bind.annotation.RequestParam(required=false) String language) {

        // 점포 ID는 API 계약에 따라 양의 64비트 정수만 허용한다.
        RequestParameter.requirePositiveId("storeId", storeId, "양의 점포 ID를 입력해 주세요.");

        // 기존 요청 DTO에서 품목 ID와 예정 입고일을 검증한다.
        // JSON 입력 타입과 날짜 형식, 실제 존재하는 날짜인지 확인한다.
        RecommendationRequest request =
                RecommendationRequest.parse(body);
        String selected=presentation.language(principal,language);

        // 인증된 점주의 권한과 이용권을 검사하고 추천을 실행한다.
        // 수량 계산과 스냅샷 저장은 서비스의 트랜잭션에서 처리한다.
        RecommendationResponse result =
                recommendationFacade.recommend(principal, storeId, request);

        // 추천 스냅샷이 생성되면 201을 반환한다.
        // 산출 근거가 부족하면 저장 없이 사유와 함께 200을 반환한다.
        int status = result.id() == null ? 200 : 201;

        // 실제 HTTP 상태와 공통 응답 본문의 상태를 동일하게 맞춘다.
        return ResponseEntity.status(status)
                .body(ApiResponse.success(status, presentation.localize(result,selected)));
    }
}
