package com.stockflow.stockflow.notification.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.enums.SignupMethod;
import com.stockflow.stockflow.account.service.SmtpVerificationMail;
import com.stockflow.stockflow.notification.entity.Notification;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.store.entity.Store;
import java.time.LocalDateTime;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class MailLanguageTemplatesTest {
    @ParameterizedTest @ValueSource(strings={"ko","en","ja","zh-CN"})
    void verificationTemplatesKeepExactCodeAndValidity(String language) {
        var sender=mock(JavaMailSender.class); var settings=mock(AuthSettings.class); when(settings.mailFrom()).thenReturn("mail@example.test");
        new SmtpVerificationMail(sender,settings).send("owner@example.test","001234",language);
        var capture=ArgumentCaptor.forClass(SimpleMailMessage.class); verify(sender).send(capture.capture());
        var mail=capture.getValue(); assertThat(mail.getText()).contains("001234","5");
        assertThat(mail.getTo()).containsExactly("owner@example.test");
        assertThat(mail.getSubject()).isEqualTo(switch(language){case "ko"->"StockFlow 이메일 확인";case "en"->"StockFlow email verification";case "ja"->"StockFlow メール認証";default->"StockFlow 邮箱验证";});
    }
    static Stream<Arguments> notifications() {
        return Stream.of("ko","en","ja","zh-CN").flatMap(language->Stream.of(NotificationType.STOCK_SHORTAGE,NotificationType.STOCK_EXCESS,NotificationType.ENTITLEMENT_EXPIRY)
                .map(type->Arguments.of(language,type)));
    }
    @ParameterizedTest @MethodSource("notifications")
    void notificationsUseAccountLanguageAndPreserveIdentityValues(String language,NotificationType type) {
        var owner=mock(Owner.class); when(owner.getPreferredLanguage()).thenReturn(language); when(owner.getEmail()).thenReturn("recipient@example.test");
        when(owner.getDisplayName()).thenReturn("합성 점주 001"); when(owner.getId()).thenReturn(123L); when(owner.getSignupMethod()).thenReturn(SignupMethod.EMAIL);
        var store=mock(Store.class); when(store.getName()).thenReturn("DEMO 20 2026-12-28");
        var notification=Notification.create(owner,type==NotificationType.ENTITLEMENT_EXPIRY ? null : store,null,type,"demo:days:3",LocalDateTime.of(2026,12,28,0,0),true);
        var mail=NotificationEmailTemplates.render(notification);
        assertThat(mail.getTo()).containsExactly("recipient@example.test"); assertThat(mail.getText()).contains("합성 점주 001","123","EMAIL");
        if(type==NotificationType.ENTITLEMENT_EXPIRY) assertThat(mail.getText()).contains("3");
        else assertThat(mail.getSubject()).contains("DEMO 20 2026-12-28");
        String[] subjects=switch(language) {
            case "ko"->new String[]{"재고 부족","재고 과잉","이용권 만료"};
            case "en"->new String[]{"Low stock","Excess stock","Subscription expiry"};
            case "ja"->new String[]{"在庫不足","過剰在庫","利用権期限"};
            default->new String[]{"库存不足","库存过剩","使用权到期"};
        };
        int index=type==NotificationType.STOCK_SHORTAGE ? 0 : type==NotificationType.STOCK_EXCESS ? 1 : 2;
        assertThat(mail.getSubject()).contains(subjects[index]);
        assertThat(mail.getText()).contains(switch(language){case "ko"->"점주 표시 이름";case "en"->"Owner display name";case "ja"->"オーナー表示名";default->"店主显示名称";});
    }
}
