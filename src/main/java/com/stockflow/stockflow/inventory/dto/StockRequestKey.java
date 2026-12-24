package com.stockflow.stockflow.inventory.dto;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import java.util.UUID;
import java.util.regex.Pattern;

/** 실입고·판매·출고 등록 API의 요청 키 검증을 공통으로 처리한다. */
public final class StockRequestKey {

    // 하이픈을 포함한 표준 UUID 형식만 허용한다.
    private static final Pattern REQUEST_KEY_FORMAT =
            Pattern.compile("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    private StockRequestKey() {}

    /** 기존 호출자의 헤더 생략을 허용하고 전달된 UUID를 정규화한다. */
    public static String parse(String value) {
        // 요청 키가 없는 기존 호출은 중복 방지 대상에서 제외한다.
        if (value == null) {
            return null;
        }

        // 빈 문자열과 잘못된 UUID는 필드 형식 오류로 반환한다.
        if (!REQUEST_KEY_FORMAT.matcher(value).matches()) {
            throw new InvalidFieldException("Idempotency-Key", FieldErrorCode.INVALID_FORMAT,
                    "재고 변경 요청 키는 UUID 형식이어야 합니다.");
        }

        // 대소문자 차이로 동일한 요청 키가 별도로 처리되지 않도록 통일한다.
        return UUID.fromString(value).toString();
    }
}