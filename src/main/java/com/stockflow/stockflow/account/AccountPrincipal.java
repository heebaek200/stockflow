package com.stockflow.stockflow.account;

/** Identifies an authenticated account and its current Redis login. */
public record AccountPrincipal(long accountId, AccountRole role, String sessionId) {}
