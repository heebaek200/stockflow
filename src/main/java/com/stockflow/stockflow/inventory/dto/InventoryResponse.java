package com.stockflow.stockflow.inventory.dto;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.enums.ItemKind;
import com.stockflow.stockflow.inventory.enums.MovementType;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/** 품목과 재고 API가 공개하는 응답 필드를 정의한다. */
public final class InventoryResponse {
    private InventoryResponse() {}

    public record ItemView(long id, String name, InventoryUnit baseUnit, ItemKind itemKind,
                           Long defaultSaleUnitPrice, Long shortageThreshold, Long overstockThreshold,long translationSourceVersion) {

        /** 품목 엔티티에서 공개 계약에 정의된 필드만 꺼낸다. */
        public static ItemView from(Item item) {
            return new ItemView(item.getId(), item.getName(), item.getBaseUnit(), item.getItemKind(),
                    item.getDefaultSaleUnitPrice(), item.getShortageThreshold(), item.getOverstockThreshold(),item.getTranslationSourceVersion());
        }
    }

    public record ItemPage(List<ItemView> items, long page, long size, long totalElements) {}

    public record Stock(long itemId, long quantity, InventoryUnit unit, long version) {

        /** 동일한 현재고 행에서 수량과 그 수량에 해당하는 버전을 함께 읽는다. */
        public static Stock from(StockBalance balance) {
            return new Stock(balance.getItem().getId(), balance.getQuantity(),
                    balance.getItem().getBaseUnit(), balance.getVersion());
        }
    }

    public record Movement(long id, long version, MovementType type,
                           OffsetDateTime occurredAt, long quantityDelta) {

        /** DB에 UTC로 저장된 변동 시각에 UTC 오프셋을 붙여 반환한다. */
        public static Movement from(StockMovement movement) {
            return new Movement(movement.getId(), movement.getBalanceVersion(), movement.getMovementType(),
                    movement.getOccurredAt().atOffset(ZoneOffset.UTC), movement.getQuantityDelta());
        }
    }

    public record Movements(Stock stock, List<Movement> items) {}

    public record InitialStock(long id, Stock stock) {}
}
