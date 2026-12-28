package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.notification.entity.Notification;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.account.service.PreferredLanguages;
import org.springframework.mail.SimpleMailMessage;

/** 코드·이름·식별값은 변환하지 않고 기존 이메일의 고정 문구만 선택한다. */
final class NotificationEmailTemplates {
    private NotificationEmailTemplates() {}
    static SimpleMailMessage render(Notification notification) {
        var owner=notification.getOwner(); var store=notification.getStore();
        String language=PreferredLanguages.require(owner.getPreferredLanguage());
        int lang=switch(language) { case "ko"->0;case "en"->1;case "ja"->2;case "zh-CN"->3;default->throw new IllegalArgumentException(); };
        String subject,detail;
        if(notification.getTypeCode()==NotificationType.STOCK_SHORTAGE || notification.getTypeCode()==NotificationType.STOCK_EXCESS) {
            subject=(notification.getTypeCode()==NotificationType.STOCK_SHORTAGE
                    ? pick(lang,"재고 부족 알림","Low stock notification","在庫不足のお知らせ","库存不足通知")
                    : pick(lang,"재고 과잉 알림","Excess stock notification","過剰在庫のお知らせ","库存过剩通知"))+" · "+store.getName();
            detail=pick(lang,"점포: ","Store: ","店舗: ","门店: ")+store.getName();
        } else {
            int marker=notification.getEventKey().lastIndexOf(":days:");
            if(marker<0) throw new IllegalStateException("이용권 만료 알림 키 형식이 올바르지 않습니다.");
            int days=Integer.parseInt(notification.getEventKey().substring(marker+6));
            subject=pick(lang,"이용권 만료 예정 알림","Subscription expiry notification","利用権期限のお知らせ","使用权到期通知");
            detail=(days==7 ? pick(lang,"이용권 만료 1주일 전입니다.","Your subscription expires in 1 week.","利用権の有効期限まで1週間です。","您的使用权将在1周后到期。")
                    : pick(lang,"이용권이 %s일 후 만료됩니다.","Your subscription expires in %s days.","利用権は%s日後に期限切れになります。","您的使用权将在%s天后到期。").formatted(days))
                    +"\n"+pick(lang,"이 안내는 점주 계정 전체의 모든 점포에 적용됩니다.","This notice applies to all stores in the owner account.","この案内はオーナーアカウントのすべての店舗に適用されます。","此通知适用于店主账户下的所有门店。");
        }
        var message=new SimpleMailMessage(); message.setTo(owner.getEmail()); message.setSubject(subject);
        message.setText(pick(lang,"점주 표시 이름: ","Owner display name: ","オーナー表示名: ","店主显示名称: ")+owner.getDisplayName()
                +"\n"+pick(lang,"가입 방식: ","Signup method: ","登録方法: ","注册方式: ")+owner.getSignupMethod().name()
                +"\n"+pick(lang,"계정 ID: ","Account ID: ","アカウント ID: ","账户 ID: ")+owner.getId()+"\n"+detail);
        return message;
    }
    private static String pick(int language,String... values) { return values[language]; }
}
