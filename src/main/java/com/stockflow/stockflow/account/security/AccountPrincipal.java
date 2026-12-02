package com.stockflow.stockflow.account.security;

/** 인증된 계정의 ID·역할과 Redis 로그인 식별자를 함께 보관한다. */
public record AccountPrincipal(long accountId, AccountRole role, String sessionId) {}
