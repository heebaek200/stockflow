package com.stockflow.stockflow.account.dto;

/** 브라우저 응답 본문에 액세스 토큰과 유효 시간만 담는다. */
public record TokenResponse(String accessToken, long expiresIn) {}
