package com.stockflow.stockflow.account.service;

import com.stockflow.stockflow._core.config.AuthSettings;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.SimpleMailMessage;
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
        send(email,code,"ko");
    }
    @Override
    public void send(String email,String code,String language) {
        PreferredLanguages.require(language,"language");
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        switch(language) {
            case "ko" -> { message.setSubject("StockFlow 이메일 확인"); message.setText("StockFlow 가입 확인 코드: " + code + "\n5분 안에 입력해 주세요."); }
            case "en" -> { message.setSubject("StockFlow email verification"); message.setText("StockFlow signup verification code: " + code + "\nEnter it within 5 minutes."); }
            case "ja" -> { message.setSubject("StockFlow メール認証"); message.setText("StockFlow 登録確認コード: " + code + "\n5分以内に入力してください。"); }
            case "zh-CN" -> { message.setSubject("StockFlow 邮箱验证"); message.setText("StockFlow 注册验证码: " + code + "\n请在5分钟内输入。"); }
        }
        sender.send(message);
    }
}
