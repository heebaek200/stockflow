package com.stockflow.stockflow.account.service;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** CI에서만 메일을 애플리케이션 메모리에 보관하며, 테스트 코드가 직접 조회한다. */
@Component
@Profile("ci")
public class TestMailbox implements VerificationMail {
    private final ConcurrentMap<String, String> codes = new ConcurrentHashMap<>();

    @Override
    public void send(String email, String code) {
        codes.put(email, code);
    }

    /** 자동 검증에서 사용할 확인 코드를 꺼내고 메일함에서 삭제한다. */
    public Optional<String> takeCode(String email) {
        return Optional.ofNullable(codes.remove(email));
    }
}
