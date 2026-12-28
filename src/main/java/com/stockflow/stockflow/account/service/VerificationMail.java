package com.stockflow.stockflow.account.service;

/** 실행 환경에 맞는 발송기로 이메일 확인 코드를 전달한다. */
public interface VerificationMail {
    void send(String email, String code);
    default void send(String email,String code,String language) { send(email,code); }
}
