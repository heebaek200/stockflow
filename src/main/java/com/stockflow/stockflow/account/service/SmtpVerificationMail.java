package com.stockflow.stockflow.account.service;

import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow._core.mail.BrandedMail;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** 로컬 테스트 메일함이나 해당 환경에 설정된 SMTP 서버로 이메일 확인 코드를 보낸다. */
@Component
@Profile("!ci")
public class SmtpVerificationMail implements VerificationMail {
    private final JavaMailSender sender;
    private final String from;

    public SmtpVerificationMail(JavaMailSender sender, AuthSettings settings) {
        if (settings.mailFrom().isBlank()) {
            throw new IllegalArgumentException("MAIL_FROM is required for SMTP delivery");
        }
        this.sender = sender;
        this.from = settings.mailFrom();
    }

    @Override
    public void send(String email, String code) {
        String title = "가입 이메일 인증";
        String instruction = "가입 화면에 아래 인증번호를 입력해 주세요.";
        String validity = "유효 시간 " + EmailVerification.CODE_VALIDITY_MINUTES + "분 (발급 시점부터)";
        String unsolicited = "이메일 인증을 요청하지 않으셨다면 이 메일을 무시해 주세요.";
        sender.send(BrandedMail.prepare(sender, from, email, "StockFlow 이메일 확인", title,
                String.join("\n", "StockFlow", title, instruction, "인증번호: " + code, validity, unsolicited),
                BrandedMail.paragraph(instruction) + BrandedMail.verificationCode(code, validity)
                        + BrandedMail.paragraph(unsolicited)));
    }
}
