package com.stockflow.stockflow.translation.entity;

/** 저장 상태이며 원본 접근 권한을 대신하지 않는다. */
public enum TranslationStatus { PENDING, PROCESSING, COMPLETED, FAILED, INVALID }
