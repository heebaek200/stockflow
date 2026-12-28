package com.stockflow.stockflow.translation.provider;

/** 내부 중단 사유만 보관하며 원문·공급자 예외 체인은 포함하지 않는다. */
public final class TranslationSendDenied extends RuntimeException {
    private final String code;
    public TranslationSendDenied(String code) { super(code,null,false,false); this.code=code; }
    public String code() { return code; }
}
