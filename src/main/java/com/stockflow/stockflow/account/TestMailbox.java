package com.stockflow.stockflow.account;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Captures CI messages in process without exposing an HTTP endpoint. */
@Component
@Profile("ci")
public class TestMailbox implements VerificationMail {
    private final ConcurrentMap<String, String> codes = new ConcurrentHashMap<>();

    @Override
    public void send(String email, String code) {
        codes.put(email, code);
    }

    /** Retrieves and clears a captured code for automated verification. */
    public Optional<String> takeCode(String email) {
        return Optional.ofNullable(codes.remove(email));
    }
}
