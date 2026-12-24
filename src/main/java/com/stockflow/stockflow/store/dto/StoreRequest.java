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
        if (name != null) {
            int start = 0;
            int end = name.length();
            while (start < end && isNameSpace(name.charAt(start))) start++;
            while (end > start && isNameSpace(name.charAt(end - 1))) end--;
            name = name.substring(start, end);
        }
    }

    /** Java 공백과 함께 브라우저 trim()이 제거하는 줄 바꿈 없는 공백과 BOM도 처리한다. */
    private static boolean isNameSpace(char ch) {
        return Character.isWhitespace(ch) || Character.isSpaceChar(ch) || ch == '\uFEFF';
    }
}
