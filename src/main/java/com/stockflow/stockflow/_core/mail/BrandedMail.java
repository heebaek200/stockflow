package com.stockflow.stockflow._core.mail;

import static org.springframework.web.util.HtmlUtils.htmlEscape;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/** StockFlow 라이트 테마의 HTML과 일반 텍스트를 같은 메일로 보낸다. */
public final class BrandedMail {
    private static final ClassPathResource LOGO = new ClassPathResource("mail/stockflow-logo.png");

    private BrandedMail() {
    }

    /** 메일 본문에 함께 표시할 이름과 값이다. */
    public record Field(String label, String value) {
    }

    /** 업무 유형별 라이트 테마의 핵심 정보 배경과 글자 색이다. */
    public enum Tone {
        VERIFICATION("#e0f4f0", "#067669"),
        SHORTAGE("#fff1df", "#864902"),
        EXCESS("#efedfc", "#6b52a8"),
        EXPIRY("#e5efff", "#315fa8");

        private final String background;
        private final String foreground;

        Tone(String background, String foreground) {
            this.background = background;
            this.foreground = foreground;
        }
    }

    /** SMTP 호출 전에 HTML·일반 텍스트·인라인 로고를 담은 메시지를 준비한다. */
    public static MimeMessage prepare(JavaMailSender sender, String from, String to, String subject,
                                      String title, String text, String content) {
        MimeMessage message = sender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(
                    message, MimeMessageHelper.MULTIPART_MODE_RELATED, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(text, layout(title, content));
            helper.addInline("stockflow-logo", new ByteArrayResource(LOGO.getContentAsByteArray()), "image/png");
            message.saveChanges();
            return message;
        } catch (IOException | MessagingException failure) {
            throw new MailPreparationException(failure);
        }
    }

    /** 메일 클라이언트용 인라인 스타일을 적용한 일반 안내 문단을 구성한다. */
    public static String paragraph(String text) {
        return "<p style=\"margin:0 0 14px;color:#53677e\">" + htmlEscape(text) + "</p>";
    }

    /** 짧은 핵심 안내를 강조한다. */
    public static String notice(Tone tone, String text) {
        return panel(tone, "<strong>" + htmlEscape(text) + "</strong>");
    }

    /** 인증번호와 유효 시간을 중앙에 배치한다. */
    public static String verificationCode(String code, String validity) {
        return panel(Tone.VERIFICATION, """
                <div style="text-align:center">
                  <strong>인증번호</strong>
                  <div style="font-size:32px;font-weight:bold;letter-spacing:5px">%s</div>
                  <strong>%s</strong>
                </div>
                """.formatted(htmlEscape(code), htmlEscape(validity)));
    }

    /** 재고 유형의 핵심 필드를 하나의 패널로 배치한다. */
    public static String highlights(Tone tone, List<Field> fields) {
        return panel(tone, rows(fields));
    }

    /** 계정 정보를 핵심 메일 내용 아래에 배치한다. */
    public static String details(List<Field> fields) {
        return "<div style=\"border-top:1px solid #dce5ed;padding-top:9px;font-size:13px\">"
                + rows(fields) + "</div>";
    }

    private static String panel(Tone tone, String content) {
        return "<div style=\"margin:0 0 14px;padding:12px 14px;border-radius:7px;background:"
                + tone.background + ";color:" + tone.foreground + "\">" + content + "</div>";
    }

    private static String rows(List<Field> fields) {
        StringBuilder html = new StringBuilder("<table width=\"100%\" cellpadding=\"0\" cellspacing=\"0\">");
        for (Field field : fields) {
            html.append("""
                    <tr>
                      <th scope="row" style="padding:3px 8px 3px 0;text-align:left;font-weight:normal">%s</th>
                      <td style="padding:3px 0;text-align:right;font-weight:bold;overflow-wrap:anywhere">%s</td>
                    </tr>
                    """.formatted(htmlEscape(field.label()), htmlEscape(field.value())));
        }
        return html.append("</table>").toString();
    }

    private static String layout(String title, String content) {
        return """
                <!doctype html>
                <html lang="ko">
                <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="color-scheme" content="light"><title>%s</title></head>
                <body style="margin:0;background:#f1f5f9;color:#152d46;font:15px/1.55 'Malgun Gothic',Arial,sans-serif">
                  <div style="padding:20px 12px">
                    <table role="presentation" width="100%%" cellpadding="0" cellspacing="0"
                        style="max-width:520px;margin:auto;border:1px solid #dce5ed;border-radius:11px;background:#fff">
                      <tr><td style="padding:13px 20px;background:#142b46;border-radius:10px 10px 0 0;color:#fff">
                        <img src="cid:stockflow-logo" width="26" height="26" alt="" style="vertical-align:middle">
                        <strong style="font-size:18px;vertical-align:middle">StockFlow</strong>
                      </td></tr>
                      <tr><td style="padding:18px 20px 20px">
                        <h1 style="margin:0 0 9px;font-size:23px;line-height:1.25">%s</h1>
                        %s
                      </td></tr>
                    </table>
                  </div>
                </body></html>
                """.formatted(htmlEscape(title), htmlEscape(title), content);
    }
}
