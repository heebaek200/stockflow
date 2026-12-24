package com.stockflow.stockflow.store.dto;

import com.stockflow.stockflow.store.entity.Store;

/** 점포 기본 정보 API 응답이다. */
public record StoreResponse(
        Long id,
        String name,
        String areaCode,
        String salesBand,
        String sizeBand,
        boolean deletable) {

    /** 영속 점포에서 API 응답을 만든다. */
    public static StoreResponse from(Store store, boolean deletable) {
        return new StoreResponse(store.getId(), store.getName(), store.getAreaCode(),
                store.getSalesBand(), store.getSizeBand(), deletable);
    }
}
