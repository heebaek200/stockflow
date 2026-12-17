package com.stockflow.stockflow.notification.controller;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.notification.service.NotificationCreationService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

// TODO - 테스트 코드 삭제 예정
/** 로컬과 CI에서 로그인한 점주의 이용권 만료 알림을 재현한다. */
@Profile({"local", "ci"})
@RequiredArgsConstructor
@RestController
public class NotificationTestApiController {

    private final NotificationCreationService notifications;
    private final Clock clock;

    /** 현재 점주에게 7일·3일·1일 전 알림을 각각 한 번 생성한다. */
    @PostMapping("/api/notifications/test/entitlement-expiry")
    public ResponseEntity<Void> sendEntitlementExpiryAlerts(@AuthenticationPrincipal AccountPrincipal principal) {
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        notifications.createTestEntitlementExpiryAlerts(principal.accountId(),
                LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        return ResponseEntity.noContent().build();
    }
}
