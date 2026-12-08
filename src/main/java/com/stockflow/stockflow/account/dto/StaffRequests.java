package com.stockflow.stockflow.account.dto;

import jakarta.validation.constraints.*;

/** 점원 관리 API의 입력 계약을 정의한다. */
public final class StaffRequests {
    private StaffRequests() {}

    /** 계정과 최초 배정·권한을 함께 생성하는 요청이다. */
    public record Create(@NotNull @Positive Long storeId, @NotBlank @Size(max = 64) String loginId,
            @NotBlank @Size(max = 100) String displayName, @NotBlank String password,
            @NotNull Boolean canViewDashboard, @NotNull Boolean canCorrectReceipt) {}

    /** 점주가 새 비밀번호를 지정하는 요청이다. */
    public record ResetPassword(@NotBlank String newPassword) {}

    /** 점원 본인의 현재 비밀번호 확인과 변경 요청이다. */
    public record ChangePassword(@NotBlank String currentPassword, @NotBlank String newPassword) {}

    /** 생성된 계정과 배정 상태를 반환하며 비밀번호·인증 버전은 공개하지 않는다. */
    public record Created(long id, long storeId, String loginId, String displayName,
            boolean assignmentActive, boolean canViewDashboard, boolean canCorrectReceipt) {}
}
