package com.stockflow.stockflow.store.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 점포 등록과 수정에 사용하는 기본 정보 요청이다. */
public record StoreRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(min = 1, max = 64) String areaCode,
        @Size(min = 1, max = 32) String salesBand,
        @Size(min = 1, max = 32) String sizeBand) {
    /** 점포명 양끝 공백만 제거하고 기존 상권 코드는 그대로 둔다. */
    public StoreRequest {
        if (name != null) name = name.strip();
    }
}
