package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.notification.entity.EmailDelivery;
import com.stockflow.stockflow.notification.repository.EmailDeliveryRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 이메일 발송 시도 선점과 결과 상태를 독립 트랜잭션으로 저장한다. */
@Service
@RequiredArgsConstructor
public class EmailDeliveryStateService {

    private final EmailDeliveryRepository deliveries;

    /** 최초 발송 시도를 원자적으로 선점하고 시도 횟수를 먼저 커밋한다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean claimInitialAttempt(long notificationId, LocalDateTime attemptedAt) {
        return deliveries.claimInitialAttempt(notificationId, attemptedAt) == 1;
    }

    /** 발송에 필요한 관계 데이터를 별도 읽기 트랜잭션에서 모두 불러온다. */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public Optional<EmailDelivery> findForSending(long notificationId) {
        return deliveries.findForSendingByNotificationId(notificationId);
    }

    /** SMTP 접수 성공 상태를 독립 트랜잭션으로 커밋한다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int markSent(long notificationId, LocalDateTime sentAt) {
        return deliveries.markSent(notificationId, sentAt);
    }

    /** SMTP 발송 실패 상태를 독립 트랜잭션으로 커밋한다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int markFailed(long notificationId) {
        return deliveries.markFailed(notificationId);
    }
}
