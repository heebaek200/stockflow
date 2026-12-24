package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow._core.mail.BrandedMail;
import com.stockflow.stockflow._core.mail.BrandedMail.Field;
import com.stockflow.stockflow._core.mail.BrandedMail.Tone;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.notification.entity.EmailDelivery;
import com.stockflow.stockflow.notification.entity.Notification;
import com.stockflow.stockflow.notification.entity.StockMailSnapshot;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.store.entity.Store;
import jakarta.mail.internet.MimeMessage;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** 알림 이메일을 한 번 발송하고 SMTP 접수 결과를 기록한다. */
@Slf4j
@Service
public class EmailDeliveryService {
    private static final DateTimeFormatter STOCK_ALERT_TIME = DateTimeFormatter
            .ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)
            .withZone(ZoneId.of("Asia/Seoul"));

    private final EmailDeliveryStateService deliveryState;
    private final JavaMailSender mailSender;
    private final Clock clock;
    private final String mailFrom;

    public EmailDeliveryService(EmailDeliveryStateService deliveryState, JavaMailSender mailSender,
                                Clock clock, AuthSettings settings) {
        this.deliveryState = deliveryState;
        this.mailSender = mailSender;
        this.clock = clock;
        this.mailFrom = settings.mailFrom();
    }

    /** 이미 처리된 발송 행은 건너뛰고 최초 SMTP 시도 결과만 저장한다. */
    public void sendIfPending(long notificationId) {
        LocalDateTime attemptedAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        if (!deliveryState.claimInitialAttempt(notificationId, attemptedAt)) {
            return;
        }

        MimeMessage message;
        try {
            if (mailFrom == null || mailFrom.isBlank()) {
                throw new IllegalStateException("알림 메일 발신 주소가 없습니다.");
            }
            EmailDelivery delivery = deliveryState.findForSending(notificationId)
                    .orElseThrow(() -> new IllegalStateException("이메일 발송 행이 없습니다."));
            if (!(Hibernate.unproxy(delivery.getNotification().getOwner()) instanceof Owner owner)) {
                deliveryState.markFailed(notificationId);
                return;
            }
            message = prepareMessage(delivery, owner);
        } catch (RuntimeException failure) {
            deliveryState.markFailed(notificationId);
            log.warn("알림 이메일 발송 준비 실패: notificationId={}", notificationId);
            return;
        }

        try {
            mailSender.send(message);
        } catch (RuntimeException failure) {
            // SMTP 접수 후 응답을 잃었을 수 있어 선점 이력을 보존한다.
            log.warn("알림 이메일 SMTP 접수 확인 필요: notificationId={}", notificationId);
            return;
        }
        if (deliveryState.markSent(notificationId, attemptedAt) != 1) {
            throw new IllegalStateException("이메일 발송 성공 상태를 저장하지 못했습니다.");
        }
    }

    /** 저장된 재고값과 해당 알림의 점주·점포 정보로 발송할 메일을 구성한다. */
    private MimeMessage prepareMessage(EmailDelivery delivery, Owner owner) {
        Notification notification = delivery.getNotification();
        Store store = notification.getStore();
        NotificationType type = notification.getTypeCode();
        String title;
        String subject;
        StringBuilder text = new StringBuilder("StockFlow\n");
        StringBuilder html = new StringBuilder();
        List<Field> account = new ArrayList<>();

        if (type == NotificationType.ENTITLEMENT_EXPIRY) {
            title = "이용권 만료 예정 알림";
            subject = title;
            int days = expiryDaysBefore(notification.getEventKey());
            String expiry = days == 7 ? "이용권 만료 1주일 전입니다." : "이용권이 " + days + "일 후 만료됩니다.";
            String scope = "이 안내는 점주 계정 전체의 모든 점포에 적용됩니다.";
            text.append(title).append('\n').append(expiry).append('\n').append(scope).append('\n');
            html.append(BrandedMail.notice(Tone.EXPIRY, expiry)).append(BrandedMail.paragraph(scope));
        } else {
            boolean shortage = type == NotificationType.STOCK_SHORTAGE;
            title = shortage ? "재고 부족 알림" : "재고 과잉 알림";
            subject = title + " · " + store.getName();
            text.append(title).append('\n');
            addStockDetails(delivery.stockSnapshot(), shortage, text, html);
            String time = "알림 생성 시각 (한국 시간): "
                    + STOCK_ALERT_TIME.format(notification.getNotifiedAt().toInstant(ZoneOffset.UTC));
            text.append(time).append('\n');
            html.append(BrandedMail.paragraph(time));
            account.add(new Field("점포명", store.getName()));
        }

        account.add(new Field("점주 표시 이름", owner.getDisplayName()));
        account.add(new Field("가입 방식", switch (owner.getSignupMethod()) {
            case EMAIL -> "직접 가입";
            case NAVER -> "네이버";
            case GOOGLE -> "Google";
        }));
        account.add(new Field("계정 ID", owner.getId().toString()));
        appendFields(text, account);
        html.append(BrandedMail.details(account));
        return BrandedMail.prepare(mailSender, mailFrom, owner.getEmail(), subject, title, text.toString(), html.toString());
    }

    /** 스냅샷이 없는 기존 대기 건은 기존 점포·계정 정보로 발송한다. */
    private static void addStockDetails(StockMailSnapshot stock, boolean shortage, StringBuilder text,
                                        StringBuilder html) {
        if (stock == null) {
            return;
        }
        String summary = shortage ? "부족 기준보다 재고가 적은 품목입니다." : "과잉 기준보다 재고가 많은 품목입니다.";
        String caption = "아래 수량과 기준은 알림 생성 당시의 값입니다.";
        String unit = quantityUnit(stock.baseUnit());
        List<Field> fields = List.of(
                new Field("품목명", stock.itemName()),
                new Field("현재고", stock.quantity() + unit),
                new Field(shortage ? "부족 기준" : "과잉 기준", stock.threshold() + unit));
        text.append(summary).append('\n').append(caption).append('\n');
        appendFields(text, fields);
        html.append(BrandedMail.paragraph(summary))
                .append(BrandedMail.highlights(shortage ? Tone.SHORTAGE : Tone.EXCESS, fields))
                .append(BrandedMail.paragraph(caption));
    }

    private static String quantityUnit(InventoryUnit unit) {
        return switch (unit) {
            case EA -> "개";
            case G -> " g";
            case ML -> " mL";
        };
    }

    private static void appendFields(StringBuilder text, List<Field> fields) {
        for (Field field : fields) {
            text.append(field.label()).append(": ").append(field.value()).append('\n');
        }
    }

    /** 이용권 이벤트 키에서 계약된 사전 일수를 읽는다. */
    private static int expiryDaysBefore(String eventKey) {
        int marker = eventKey.lastIndexOf(":days:");
        if (marker < 0) {
            throw new IllegalStateException("이용권 만료 알림 키 형식이 올바르지 않습니다.");
        }
        return Integer.parseInt(eventKey.substring(marker + ":days:".length()));
    }
}
