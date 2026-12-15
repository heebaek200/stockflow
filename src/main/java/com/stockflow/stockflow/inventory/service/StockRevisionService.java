package com.stockflow.stockflow.inventory.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.dto.InventoryResponse;
import com.stockflow.stockflow.inventory.dto.StockRevisionRequest;
import com.stockflow.stockflow.inventory.dto.StockRevisionResponse;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.entity.StockReceiptLine;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.inventory.repository.StockReceiptLineRepository;
import com.stockflow.stockflow.inventory.repository.StockReceiptRepository;
import com.stockflow.stockflow.inventory.service.StockChangeService.RevisionDelta;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 입고·판매 원본을 보존하면서 정정과 취소의 증감량을 재고에 반영한다. */
@Service
@RequiredArgsConstructor
public class StockRevisionService {
    private static final List<MovementType> REVISION_TYPES =
            List.of(MovementType.CORRECTION, MovementType.CANCELLATION);

    private final StoreAuthorization authorization;
    private final StockReceiptRepository receipts;
    private final StockReceiptLineRepository lines;
    private final StockMovementRepository movements;
    private final ItemRepository items;
    private final StockChangeService changes;
    private final Clock clock;

    /**
     * 유효 이용권의 소유 점주 또는 정정 권한 점원이 입고 상세 한 건을 정정한다.
     *
     * @param principal 인증된 작업자
     * @param storeId 원본 입고가 속한 점포 ID
     * @param receiptId 원본 입고 ID
     * @param lineId 해당 입고에 속한 상세 ID
     * @param request 정정 후 유효 수량과 사유
     * @return 새 재고 변동 ID와 반영 직후 현재고
     * @throws BusinessException 권한·이용권이 없거나, 원본이 범위 밖이거나,
     *         이미 취소됐거나, 재고가 부족한 경우
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockRevisionResponse.Applied correctReceiptLine(
            AccountPrincipal principal, long storeId, long receiptId, long lineId,
            StockRevisionRequest.ReceiptCorrection request) {
        authorization.require(principal, storeId, StoreAuthorization.Permission.RECEIPT_CORRECTION);
        requireReceipt(storeId, receiptId);

        // 같은 점포에 속해도 다른 입고의 상세 ID를 이 경로에서 사용할 수 없다.
        StockReceiptLine line = lines.findByIdAndStockReceipt_Id(lineId, receiptId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        ReceiptTarget target = receiptTarget(line);
        lockItem(storeId, target.itemId());

        StockMovement movement = applyReceiptRevision(principal, storeId, target, MovementType.CORRECTION,
                request.quantity(), request.reason(), recordedAt());
        return applied(List.of(movement));
    }

    /**
     * 소유 점주가 입고 한 건의 모든 유효 수량을 되돌린다.
     *
     * <p>모든 상세와 현재고 변경을 한 트랜잭션에서 처리한다.
     * 한 품목이라도 취소할 수 없으면 앞서 반영한 품목과 취소 이력도 함께 롤백된다.
     *
     * @param principal 인증된 소유 점주
     * @param storeId 원본 입고가 속한 점포 ID
     * @param receiptId 취소할 원본 입고 ID
     * @param request 전체 입고 취소 사유
     * @return 새 품목별 재고 변동 ID와 반영 직후 현재고
     * @throws BusinessException 권한·이용권이 없거나, 원본이 범위 밖이거나,
     *         이미 취소됐거나, 한 품목이라도 재고가 부족한 경우
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockRevisionResponse.Applied cancelReceipt(
            AccountPrincipal principal, long storeId, long receiptId,
            StockRevisionRequest.Cancellation request) {
        requireOwnerWrite(principal, storeId);
        requireReceipt(storeId, receiptId);

        List<StockReceiptLine> receiptLines = lines.findByStockReceipt_IdInOrderByIdAsc(List.of(receiptId));
        if (receiptLines.isEmpty()) {
            // 생성 계약상 입고에는 상세가 있어야 한다. 빈 기록을 취소 성공으로 처리하지 않는다.
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }

        List<ReceiptTarget> targets = receiptLines.stream()
                .map(this::receiptTarget)
                .sorted(Comparator.comparingLong(ReceiptTarget::itemId))
                .toList();

        // 같은 품목을 다루는 다른 요청과 잠금 순서를 맞추기 위해 ID 오름차순으로 잠근다.
        for (ReceiptTarget target : targets) {
            lockItem(storeId, target.itemId());
        }

        // 마지막 품목의 잠금 대기까지 끝난 뒤 한 번만 시각을 정해 모든 취소 변동에 사용한다.
        Instant occurredAt = recordedAt();
        List<StockMovement> cancellations = new ArrayList<>();
        for (ReceiptTarget target : targets) {
            // 취소 후 유효 수량은 0이다. 실제 차감량은 잠금 안에서 읽은 유효 입고량으로 계산한다.
            cancellations.add(applyReceiptRevision(principal, storeId, target,
                    MovementType.CANCELLATION, 0, request.reason(), occurredAt));
        }
        return applied(cancellations);
    }

    /**
     * 소유 점주가 원본 판매의 유효 수량과 실제 판매 금액을 정정한다.
     *
     * @param principal 인증된 소유 점주
     * @param storeId 원본 판매가 속한 점포 ID
     * @param saleId 원본 판매 변동 ID
     * @param request 정정 후 유효 수량·금액 및 사유
     * @return 새 재고 변동 ID와 반영 직후 현재고
     * @throws BusinessException 권한·이용권이 없거나, 원본이 범위 밖이거나,
     *         이미 취소됐거나, 재고가 부족한 경우
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockRevisionResponse.Applied correctSale(
            AccountPrincipal principal, long storeId, long saleId,
            StockRevisionRequest.SaleCorrection request) {
        requireOwnerWrite(principal, storeId);
        StockMovement original = requireSale(storeId, saleId);
        StockMovement movement = applySaleRevision(principal, storeId, original, MovementType.CORRECTION,
                request.quantity(), request.amount(), request.reason());
        return applied(List.of(movement));
    }

    /**
     * 소유 점주가 판매의 직전 유효 수량과 금액을 전부 되돌린다.
     *
     * @param principal 인증된 소유 점주
     * @param storeId 원본 판매가 속한 점포 ID
     * @param saleId 취소할 원본 판매 변동 ID
     * @param request 판매 취소 사유
     * @return 새 재고 변동 ID와 복원 직후 현재고
     * @throws BusinessException 권한·이용권이 없거나, 원본이 범위 밖이거나, 이미 취소된 경우
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockRevisionResponse.Applied cancelSale(
            AccountPrincipal principal, long storeId, long saleId,
            StockRevisionRequest.Cancellation request) {
        requireOwnerWrite(principal, storeId);
        StockMovement original = requireSale(storeId, saleId);

        // 수량과 금액의 목표값을 모두 0으로 전달해 앞선 정정까지 반영한 값을 취소한다.
        StockMovement movement = applySaleRevision(principal, storeId, original, MovementType.CANCELLATION,
                0, 0, request.reason());
        return applied(List.of(movement));
    }

    /** 입고 원본과 기존 조정을 잠금 안에서 읽고, 목표 수량까지의 차이만 반영한다. */
    private StockMovement applyReceiptRevision(
            AccountPrincipal principal, long storeId, ReceiptTarget target, MovementType type,
            long targetQuantity, String reason, Instant occurredAt) {
        return changes.applyRevision(principal, storeId, target.itemId(), type, target.originalId(),
                reason, occurredAt, original -> {
                    // 입고의 재고 증감량은 입고 유효 수량과 같은 방향으로 누적된다.
                    long effectiveQuantity = original.getQuantityDelta();
                    for (StockMovement revision : readRevisions(original.getId())) {
                        effectiveQuantity = Math.addExact(effectiveQuantity, revision.getQuantityDelta());
                    }
                    return new RevisionDelta(Math.subtractExact(targetQuantity, effectiveQuantity), null);
                });
    }

    /** 판매의 재고 증감과 매출 증감을 각각 계산해 같은 변동으로 저장한다. */
    private StockMovement applySaleRevision(
            AccountPrincipal principal, long storeId, StockMovement original, MovementType type,
            long targetQuantity, long targetAmount, String reason) {
        long itemId = original.getStockBalance().getItem().getId();
        lockItem(storeId, itemId);

        return changes.applyRevision(principal, storeId, itemId, type, original.getId(),
                reason, recordedAt(), lockedOriginal -> {
                    // 원본 SALE에는 재고 차감량이 음수로 저장되므로 부호를 바꿔 유효 판매량을 구한다.
                    long effectiveQuantity = Math.negateExact(lockedOriginal.getQuantityDelta());
                    long effectiveAmount = lockedOriginal.getSalesAmountDelta();

                    for (StockMovement revision : readRevisions(lockedOriginal.getId())) {
                        // 재고에 반환한 수량만큼 유효 판매량이 줄어든다. 매출 증감액은 그대로 더한다.
                        effectiveQuantity = Math.subtractExact(effectiveQuantity, revision.getQuantityDelta());
                        effectiveAmount = Math.addExact(effectiveAmount, revision.getSalesAmountDelta());
                    }

                    // 예시로 3개 판매를 취소하면 재고에는 +3, 매출에는 유효 금액의 음수를 반영한다.
                    return new RevisionDelta(Math.subtractExact(effectiveQuantity, targetQuantity),
                            Math.subtractExact(targetAmount, effectiveAmount));
                });
    }

    /** 공통 서비스의 계산 함수 안에서만 호출해, 잠금 이후의 최신 조정 이력을 읽는다. */
    private List<StockMovement> readRevisions(long originalId) {
        return movements.findLockedByRevisesMovement_IdAndMovementTypeInOrderByBalanceVersionAsc(
                originalId, REVISION_TYPES);
    }

    /** 입고 상세와 최초 RECEIPT 변동을 연결하고, 잠금에 필요한 품목 ID도 보관한다. */
    private ReceiptTarget receiptTarget(StockReceiptLine line) {
        StockMovement original = movements.findByReceiptLine_IdAndMovementType(line.getId(), MovementType.RECEIPT)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return new ReceiptTarget(line.getItem().getId(), original.getId());
    }

    /** 입고가 요청된 점포에 속하는지 확인한다. */
    private void requireReceipt(long storeId, long receiptId) {
        receipts.findByStore_IdAndId(storeId, receiptId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 같은 점포에 속한 원본 SALE만 정정·취소의 대상으로 사용한다. */
    private StockMovement requireSale(long storeId, long saleId) {
        return movements.findByIdAndStockBalance_Store_IdAndMovementType(
                        saleId, storeId, MovementType.SALE)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 입고 전체 취소와 판매 정정·취소에 소유 점주 및 이용권 조건을 적용한다. */
    private void requireOwnerWrite(AccountPrincipal principal, long storeId) {
        // STORE_WRITE는 일반 업무에서 소속 점원도 허용하므로 여기서 점주 역할을 먼저 확인한다.
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_WRITE);
    }

    /** 기록 시각을 정하기 전에 같은 점포의 품목 행을 잠근다. */
    private void lockItem(long storeId, long itemId) {
        // 유효한 원본은 논리 삭제된 품목도 정정·취소할 수 있으므로 행 존재만 확인한다.
        items.findLockedDeletionFlag(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 기록 시각의 정밀도를 UTC 저장 컬럼인 DATETIME(6)에 맞춘다. */
    private Instant recordedAt() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    /** 이번 요청의 변동 ID와 각 변동 반영 직후 현재고를 응답으로 만든다. */
    private static StockRevisionResponse.Applied applied(List<StockMovement> saved) {
        return new StockRevisionResponse.Applied(
                saved.stream().map(StockMovement::getId).toList(),
                saved.stream()
                        .map(movement -> InventoryResponse.Stock.from(movement.getStockBalance()))
                        .toList());
    }

    /** 입고 상세의 품목과 그 상세를 등록할 때 만든 원본 변동 ID다. */
    private record ReceiptTarget(long itemId, long originalId) {}
}
