package com.stockflow.stockflow.notification.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.notification.dto.NotificationPageRequest;
import com.stockflow.stockflow.notification.dto.NotificationResponse;
import com.stockflow.stockflow.notification.service.NotificationService;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 점주의 헤더 알림 조회와 읽음 처리 API를 제공한다. */
@RestController
@RequestMapping(path = "/api/notifications", produces = MediaType.APPLICATION_JSON_VALUE)
public class NotificationApiController {

    private final NotificationService notifications;

    public NotificationApiController(NotificationService notifications) {
        this.notifications = notifications;
    }

    /** 헤더 알림 목록과 전체 미열람 건수를 반환한다. */
    @GetMapping
    public ApiResponse<NotificationResponse.Page> list(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(name = "page", defaultValue = "0") long page,
            @RequestParam(name = "size", defaultValue = "20") long size) {
        return ApiResponse.success(200, notifications.list(principal, new NotificationPageRequest(page, size)));
    }

    /** 지정한 헤더 알림을 읽음 처리한다. */
    @PatchMapping("/{notificationId}/read")
    public ApiResponse<NotificationResponse.Read> read(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable("notificationId") long notificationId) {
        if (notificationId <= 0) {
            throw new InvalidFieldException("notificationId", FieldErrorCode.OUT_OF_RANGE,
                    "알림 ID는 양의 정수여야 합니다.");
        }
        return ApiResponse.success(200, notifications.read(principal, notificationId));
    }

    /** 현재 점주의 모든 미열람을 읽음 처리한다. */
    @PatchMapping("/read-all")
    public ApiResponse<NotificationResponse.Read> readAll(
            @AuthenticationPrincipal AccountPrincipal principal) {
        return ApiResponse.success(200, notifications.readAll(principal));
    }
}
