package com.stockflow.stockflow.inventory.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.dto.QuantityCheckResponse;
import com.stockflow.stockflow.inventory.dto.StockDeductionRequest;
import com.stockflow.stockflow.inventory.dto.StockReceiptRequest;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository.QuantitySample;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 신규 실입고와 판매의 이상 수량을 판정한다.
 * 비교 과정에서는 현재고와 재고 변동 이력을 변경하지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QuantityCheckService {

    private final StoreAuthorization authorization;
    private final ItemRepository items;
    private final StockMovementRepository movements;

    /**
     * 실입고 품목을 일괄 비교하고 경고 대상만 요청 순서대로 반환한다.
     * 점주와 소속 점원에게 동일한 비교 정보를 제공한다.
     */
    public QuantityCheckResponse.Receipt checkReceipt(
            AccountPrincipal principal,
            long storeId,
            List<StockReceiptRequest.Line> lines) {

        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_WRITE);

        List<Long> itemIds = lines.stream()
                .map(StockReceiptRequest.Line::itemId)
                .toList();

        // 품목별 반복 조회 없이 소속과 활성 여부를 일괄 확인한다.
        Set<Long> activeIds = new HashSet<>(items.findActiveItemIds(storeId, itemIds));
        Set<Long> seenIds = new HashSet<>();

        for (StockReceiptRequest.Line line : lines) {
            if (!seenIds.add(line.itemId())) {
                throw new InvalidFieldException(line.itemField(), FieldErrorCode.INVALID_VALUE,
                        "같은 품목을 한 번만 입력해 주세요.");
            }

            if (!activeIds.contains(line.itemId())) {
                throw new InvalidFieldException(line.itemField(), FieldErrorCode.INVALID_VALUE,
                        "이 점포의 활성 품목을 선택해 주세요.");
            }
        }

        // 최근 유효 입고 이력을 한 번에 조회하고 품목별로 분류한다.
        Map<Long, List<BigDecimal>> samples = movements.findRecentQuantitySamples(
                        storeId, itemIds, MovementType.RECEIPT.name())
                .stream()
                .collect(Collectors.groupingBy(
                        QuantitySample::getItemId,
                        Collectors.mapping(QuantitySample::getQuantity, Collectors.toList())));

        List<QuantityCheckResponse.Warning> warnings = new ArrayList<>();

        // 조회 결과의 순서와 관계없이 최초 요청 순서를 유지한다.
        for (StockReceiptRequest.Line line : lines) {
            List<BigDecimal> history = samples.getOrDefault(line.itemId(), List.of());

            QuantityWarning.receipt(line.quantity(), history)
                    .ifPresent(warning -> warnings.add(new QuantityCheckResponse.Warning(
                            line.itemId(),
                            warning.medianQuantity(),
                            warning.multiple())));
        }

        return new QuantityCheckResponse.Receipt(List.copyOf(warnings));
    }

    /**
     * 개수 단위 판매의 이상 수량을 판정한다.
     * 점원에게는 판매 이력과 비교 기준을 노출하지 않는다.
     */
    public QuantityCheckResponse.Sale checkSale(
            AccountPrincipal principal,
            long storeId,
            StockDeductionRequest.QuantityCheck request) {

        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_WRITE);

        Item item = items.findByStore_IdAndIdAndDeletedAtIsNull(storeId, request.itemId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        // 중량·부피 단위와 최소 경고 수량 미만은 이력 조회를 생략한다.
        if (item.getBaseUnit() != InventoryUnit.EA || request.quantity() < 10) {
            return new QuantityCheckResponse.Sale(false, null, null);
        }

        List<BigDecimal> samples = movements.findRecentQuantitySamples(
                        storeId, List.of(request.itemId()), MovementType.SALE.name())
                .stream()
                .map(QuantitySample::getQuantity)
                .toList();

        Optional<QuantityWarning> warning = QuantityWarning.sale(
                item.getBaseUnit(), request.quantity(), samples);

        // 점원은 경고 여부만 확인할 수 있다.
        if (warning.isEmpty() || principal.role() != AccountRole.OWNER) {
            return new QuantityCheckResponse.Sale(warning.isPresent(), null, null);
        }

        QuantityWarning result = warning.get();

        return new QuantityCheckResponse.Sale(
                true, result.medianQuantity(), result.multiple());
    }
}