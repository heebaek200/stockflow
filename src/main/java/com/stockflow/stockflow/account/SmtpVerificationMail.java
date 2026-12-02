package com.stockflow.stockflow.account;

import com.stockflow.stockflow._core.config.AuthSettings;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Uses the local test mailbox or the configured shared SMTP transport. */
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
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("StockFlow 이메일 확인");
        message.setText("StockFlow 가입 확인 코드: " + code + "\n5분 안에 입력해 주세요.");
        sender.send(message);
    }
}
