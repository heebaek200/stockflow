package com.stockflow.stockflow.account.service;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import java.util.Set;

/** 공개 언어 코드는 대소문자나 공백을 보정하지 않고 정확히 검증한다. */
public final class PreferredLanguages {
    private static final Set<String> SUPPORTED = Set.of("ko", "en", "ja", "zh-CN");
    private PreferredLanguages() {}

    public static String require(String language) {
        return require(language,"preferredLanguage");
    }
    public static String require(String language,String field) {
        if (language == null || language.isBlank()) {
            throw new InvalidFieldException(field, FieldErrorCode.REQUIRED,
                    field.equals("preferredLanguage") ? "선호 언어를 선택해 주세요." : "언어를 선택해 주세요.");
        }
        if (!SUPPORTED.contains(language)) {
            throw new InvalidFieldException(field, FieldErrorCode.INVALID_VALUE, "지원하는 언어를 선택해 주세요.");
        }
        return language;
    }
}
