package com.stockflow.stockflow.store.dto;

import com.stockflow.stockflow.store.entity.Store;
import java.util.List;
import org.springframework.data.domain.Page;

/** 점주 소유 점포의 페이지 응답이다. */
public record StoreListResponse(
        List<StoreResponse> items,
        long page,
        long size,
        long totalElements) {

    /** 점포 페이지를 API 목록 응답으로 변환한다. */
    public static StoreListResponse from(Page<Store> stores) {
        List<StoreResponse> items = stores.getContent()
                .stream()
                .map(StoreResponse::from)
                .toList();

        return new StoreListResponse(
                items,
                stores.getNumber(),
                stores.getSize(),
                stores.getTotalElements()
        );
    }
}
