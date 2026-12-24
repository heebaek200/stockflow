package com.stockflow.stockflow.store.dto;

import java.util.List;
import org.springframework.data.domain.Page;

/** 점주 소유 점포의 페이지 응답이다. */
public record StoreListResponse(
        List<StoreResponse> items,
        long page,
        long size,
        long totalElements) {

    /** 점포 페이지를 API 목록 응답으로 변환한다. */
    public static StoreListResponse from(Page<StoreResponse> stores) {
        return new StoreListResponse(
                stores.getContent(),
                stores.getNumber(),
                stores.getSize(),
                stores.getTotalElements()
        );
    }
}
