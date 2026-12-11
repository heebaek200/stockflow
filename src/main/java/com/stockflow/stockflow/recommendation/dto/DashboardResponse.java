package com.stockflow.stockflow.recommendation.dto;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import java.util.List;

/** 점포별 월 매출(원)과 품목 기준 단위의 부호 있는 순판매량이다. */
public record DashboardResponse(List<Month> months) {
    public record Month(String month, long revenue, List<ItemSales> itemSales) {}
    public record ItemSales(long itemId, String itemName, InventoryUnit unit, long quantity) {}
}
