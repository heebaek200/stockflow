package com.stockflow.stockflow.inventory.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.dto.StockRevisionRequest;
import com.stockflow.stockflow.inventory.dto.StockRevisionResponse;
import com.stockflow.stockflow.inventory.service.StockRevisionService;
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

/** 점포별 입고·판매의 정정과 취소 API를 제공한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping(path = "/api/stores/{storeId}", produces = MediaType.APPLICATION_JSON_VALUE)
public class StockRevisionApiController {
    private final StockRevisionService revisions;

    /** 입고 상세 한 건을 정정하고 새로 생성한 변동과 현재고를 반환한다. */
    @PostMapping(path = "/receipts/{receiptId}/lines/{lineId}/corrections",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockRevisionResponse.Applied>> correctReceiptLine(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long receiptId,
            @PathVariable long lineId,
            @RequestBody JsonNode body) {
        requirePositiveId("storeId", storeId);
        requirePositiveId("receiptId", receiptId);
        requirePositiveId("lineId", lineId);

        // 두 ID를 함께 전달해 서비스가 입고 헤더와 상세의 소속 관계를 확인할 수 있게 한다.
        var request = StockRevisionRequest.receiptCorrection(body);
        return created(revisions.correctReceiptLine(principal, storeId, receiptId, lineId, request));
    }

    /** 입고 한 건의 전체 상세를 취소하고 품목별 변동과 현재고를 반환한다. */
    @PostMapping(path = "/receipts/{receiptId}/cancellations",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockRevisionResponse.Applied>> cancelReceipt(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long receiptId,
            @RequestBody JsonNode body) {
        requirePositiveId("storeId", storeId);
        requirePositiveId("receiptId", receiptId);

        // 요청에서 검증할 값은 취소 사유다. 품목별 유효 수량과 취소 범위는 서비스에서 확인한다.
        var request = StockRevisionRequest.cancellation(body);
        return created(revisions.cancelReceipt(principal, storeId, receiptId, request));
    }

    /** 판매 한 건의 유효 수량과 실제 판매 금액을 정정한다. */
    @PostMapping(path = "/sales/{saleId}/corrections",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockRevisionResponse.Applied>> correctSale(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long saleId,
            @RequestBody JsonNode body) {
        requirePositiveId("storeId", storeId);
        requirePositiveId("saleId", saleId);

        // 요청은 정정 후의 수량과 금액을 담는다. 증감량은 서비스가 원본과 조정 이력을 읽어 계산한다.
        var request = StockRevisionRequest.saleCorrection(body);
        return created(revisions.correctSale(principal, storeId, saleId, request));
    }

    /** 판매 한 건의 직전 유효 수량과 금액을 취소한다. */
    @PostMapping(path = "/sales/{saleId}/cancellations",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockRevisionResponse.Applied>> cancelSale(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long saleId,
            @RequestBody JsonNode body) {
        requirePositiveId("storeId", storeId);
        requirePositiveId("saleId", saleId);

        // 서비스에 원본 판매 ID를 넘겨 취소 사유와 원본 참조가 새 변동에 남도록 한다.
        var request = StockRevisionRequest.cancellation(body);
        return created(revisions.cancelSale(principal, storeId, saleId, request));
    }

    /** HTTP 상태와 공통 응답 본문의 status를 같은 값으로 반환한다. */
    private static ResponseEntity<ApiResponse<StockRevisionResponse.Applied>> created(
            StockRevisionResponse.Applied result) {
        return ResponseEntity.status(201).body(ApiResponse.success(201, result));
    }

    /** 정수로 해석된 경로 ID가 0 이하이면 해당 필드의 범위 오류를 반환한다. */
    private static void requirePositiveId(String field, long id) {
        if (id < 1) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE,
                    "양의 ID를 입력해 주세요.");
        }
    }
}