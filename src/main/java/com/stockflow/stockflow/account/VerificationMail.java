package com.stockflow.stockflow.account;

/** Delivers a verification code for the selected environment. */
public interface VerificationMail {
    void send(String email, String code);
}
