package com.stockflow.stockflow.inventory.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.dto.StockRevisionRequest;
import com.stockflow.stockflow.inventory.dto.StockRevisionResponse;
import com.stockflow.stockflow.inventory.service.StockRevisionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 점포별 입고·판매의 정정과 취소 API를 제공한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping(path = "/api/stores/{storeId}", produces = MediaType.APPLICATION_JSON_VALUE)
public class StockRevisionApiController {
    private final StockRevisionService revisions;

    /**
     * 입고 상세 한 건의 유효 수량을 정정한다.
     *
     * @param principal 인증된 점주 또는 정정 권한 점원
     * @param storeId 요청 점포 ID
     * @param receiptId 원본 입고 ID
     * @param lineId 원본 입고 상세 ID
     * @param body 정정 후 유효 수량과 사유
     * @return HTTP 201과 새 재고 변동 ID 및 현재고
     * @throws InvalidFieldException 경로 ID나 요청 필드가 허용 범위를 벗어난 경우
     */
    @PostMapping(path = "/receipts/{receiptId}/lines/{lineId}/corrections",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockRevisionResponse.Applied>> correctReceiptLine(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long receiptId,
            @PathVariable long lineId,
            @Valid @RequestBody StockRevisionRequest.ReceiptCorrectionBody body) {
        requirePositiveId("storeId", storeId);
        requirePositiveId("receiptId", receiptId);
        requirePositiveId("lineId", lineId);

        // 두 ID를 함께 전달해 서비스가 입고 헤더와 상세의 소속 관계를 확인할 수 있게 한다.
        StockRevisionRequest.ReceiptCorrection request = body.validated();
        return created(revisions.correctReceiptLine(principal, storeId, receiptId, lineId, request));
    }

    /**
     * 입고 한 건의 전체 상세를 취소한다.
     *
     * @param principal 인증된 소유 점주
     * @param storeId 요청 점포 ID
     * @param receiptId 취소할 원본 입고 ID
     * @param body 취소 사유
     * @return HTTP 201과 새 품목별 재고 변동 ID 및 현재고
     * @throws InvalidFieldException 경로 ID나 취소 사유가 유효하지 않은 경우
     */
    @PostMapping(path = "/receipts/{receiptId}/cancellations",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockRevisionResponse.Applied>> cancelReceipt(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long receiptId,
            @Valid @RequestBody StockRevisionRequest.CancellationBody body) {
        requirePositiveId("storeId", storeId);
        requirePositiveId("receiptId", receiptId);

        // 요청에서 검증할 값은 취소 사유다. 품목별 유효 수량과 취소 범위는 서비스에서 확인한다.
        StockRevisionRequest.Cancellation request = body.validated();
        return created(revisions.cancelReceipt(principal, storeId, receiptId, request));
    }

    /**
     * 판매 한 건의 유효 수량과 실제 판매 금액을 정정한다.
     *
     * @param principal 인증된 소유 점주
     * @param storeId 요청 점포 ID
     * @param saleId 원본 판매 변동 ID
     * @param body 정정 후 유효 수량·금액 및 사유
     * @return HTTP 201과 새 재고 변동 ID 및 현재고
     * @throws InvalidFieldException 경로 ID나 요청 필드가 허용 범위를 벗어난 경우
     */
    @PostMapping(path = "/sales/{saleId}/corrections",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockRevisionResponse.Applied>> correctSale(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long saleId,
            @Valid @RequestBody StockRevisionRequest.SaleCorrectionBody body) {
        requirePositiveId("storeId", storeId);
        requirePositiveId("saleId", saleId);

        // 요청은 정정 후의 수량과 금액을 담는다. 증감량은 서비스가 원본과 조정 이력을 읽어 계산한다.
        StockRevisionRequest.SaleCorrection request = body.validated();
        return created(revisions.correctSale(principal, storeId, saleId, request));
    }

    /**
     * 판매 한 건의 직전 유효 수량과 금액을 취소한다.
     *
     * @param principal 인증된 소유 점주
     * @param storeId 요청 점포 ID
     * @param saleId 취소할 원본 판매 변동 ID
     * @param body 취소 사유
     * @return HTTP 201과 새 재고 변동 ID 및 현재고
     * @throws InvalidFieldException 경로 ID나 취소 사유가 유효하지 않은 경우
     */
    @PostMapping(path = "/sales/{saleId}/cancellations",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockRevisionResponse.Applied>> cancelSale(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long saleId,
            @Valid @RequestBody StockRevisionRequest.CancellationBody body) {
        requirePositiveId("storeId", storeId);
        requirePositiveId("saleId", saleId);

        // 서비스에 원본 판매 ID를 넘겨 취소 사유와 원본 참조가 새 변동에 남도록 한다.
        StockRevisionRequest.Cancellation request = body.validated();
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
