package com.stockflow.stockflow.inventory.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.inventory.dto.InventoryResponse;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class InventoryQueryService {
    private final ItemRepository items;
    private final StockBalanceRepository balances;
    private final StockMovementRepository movements;

    /** 요청 점포의 활성 품목만 조회하고 페이지 적용 전 건수를 돌려준다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public InventoryResponse.ItemPage list(long storeId, PaginationRequest pagination) {
        long total = items.countByStore_IdAndDeletedAtIsNull(storeId);

        // 결과 범위 밖의 유효한 페이지는 목록 쿼리 없이 전체 건수를 유지한다.
        if (pagination.offset() >= total) {
            return new InventoryResponse.ItemPage(
                    List.of(), pagination.page(), pagination.size(), total);
        }

        List<InventoryResponse.ItemView> result = items
                .findByStore_IdAndDeletedAtIsNullOrderByIdDesc(storeId, pagination.toPageRequest())
                .stream()
                .map(InventoryResponse.ItemView::from)
                .toList();

        return new InventoryResponse.ItemPage(
                result, pagination.page(), pagination.size(), total);
    }

    @Transactional(readOnly = true)
    public InventoryResponse.ItemView get(long storeId, long itemId) {
        Item item = items.findByStore_IdAndIdAndDeletedAtIsNull(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return InventoryResponse.ItemView.from(item);
    }

    @Transactional(readOnly = true)
    public InventoryResponse.@NonNull Stock stock(long storeId, long itemId) {
        return InventoryResponse.Stock.from(findBalance(storeId, itemId));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public InventoryResponse.@NonNull Movements movements(long storeId, long itemId, long afterVersion) {
        StockBalance balance = findBalance(storeId, itemId);
        long currentVersion = balance.getVersion();
        if (afterVersion > currentVersion) {
            throw new InvalidFieldException("afterVersion", FieldErrorCode.OUT_OF_RANGE,
                    "현재 재고 버전 이하를 입력해 주세요.");
        }

        List<InventoryResponse.Movement> result = movements
                .findByStockBalance_IdAndBalanceVersionGreaterThanAndBalanceVersionLessThanEqualOrderByBalanceVersionAsc(
                        balance.getId(), afterVersion, currentVersion)
                .stream().map(InventoryResponse.Movement::from).toList();
        return new InventoryResponse.Movements(InventoryResponse.Stock.from(balance), result);
    }

    /** 과거 변동 조회를 위해 논리 삭제된 품목의 현재고 참조도 유지한다. */
    private StockBalance findBalance(long storeId, long itemId) {
        return balances.findByStore_IdAndItem_Id(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }
}