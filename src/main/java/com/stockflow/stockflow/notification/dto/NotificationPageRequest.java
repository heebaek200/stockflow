package com.stockflow.stockflow.notification.dto;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;

/** 헤더 알림 목록의 페이지 조건을 검증한다. */
public record NotificationPageRequest(long page, long size) {

    public NotificationPageRequest {
        if (page < 0) {
            throw new InvalidFieldException("page", FieldErrorCode.OUT_OF_RANGE,
                    "페이지는 0 이상이어야 합니다.");
        }
        if (size < 1 || size > 100) {
            throw new InvalidFieldException("size", FieldErrorCode.OUT_OF_RANGE,
                    "페이지 크기는 1 이상 100 이하여야 합니다.");
        }
    }
}