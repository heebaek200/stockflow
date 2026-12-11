package com.stockflow.stockflow.ordering.service;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;

/**
 * 발주 품목의 중복과 수량을 저장 전에 확인한다.
 */
@NoArgsConstructor
public final class PurchaseValidation {

    /** 수량과 중복을 원래 배열 순서로 검사해 필드 오류 인덱스를 유지한다. */
    public static void order(LocalDate orderedOn, List<Long> itemIds, List<Long> quantities) {
        if (orderedOn == null) fail("orderedOn", FieldErrorCode.REQUIRED);
        if (itemIds == null || itemIds.isEmpty()) fail("items", FieldErrorCode.REQUIRED);
        if (quantities == null || quantities.size() != itemIds.size()) fail("items", FieldErrorCode.INVALID_VALUE);
        HashSet<Long> seen = new HashSet<Long>();
        for (int i = 0; i < itemIds.size(); i++) {
            Long id = itemIds.get(i), quantity = quantities.get(i);
            if (id == null) fail("items[" + i + "].itemId", FieldErrorCode.REQUIRED);
            if (id <= 0) fail("items[" + i + "].itemId", FieldErrorCode.OUT_OF_RANGE);
            if (!seen.add(id)) fail("items[" + i + "].itemId", FieldErrorCode.INVALID_VALUE);
            if (quantity == null) fail("items[" + i + "].quantity", FieldErrorCode.REQUIRED);
            if (quantity <= 0) fail("items[" + i + "].quantity", FieldErrorCode.OUT_OF_RANGE);
        }
    }

    /** 공통 필드 오류 응답에 사용할 검증 실패를 발생시킨다. */
    public static void fail(String field, FieldErrorCode code) {
        throw new InvalidFieldException(field, code, "입력값을 확인해 주세요.");
    }
}
