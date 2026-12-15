package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.notification.repository.EmailDeliveryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
@Service
public class PendingEmailDeliveryScheduler {

    private final EmailDeliveryService emailDeliveryService;
    private final EmailDeliveryRepository deliveries;

    @Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
    public void sendUnattemptedEmails() {
        for (Long notificationId :
                deliveries.findUnattemptedNotificationIds(PageRequest.of(0, 100))) {
            emailDeliveryService.sendIfPending(notificationId);
        }
    }
}
